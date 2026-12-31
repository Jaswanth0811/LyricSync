import Foundation

/// Pure-Swift Shazam-compatible audio fingerprinting.
/// Ported from hitenpatel/songprint (MIT License) with zero external dependencies.
/// Signature format originally documented by the SongRec project.
enum Songprint {
    static let sampleRate = 16000
    static let fftSize = 2048
    static let hopSize = 128
    static let fftOutputSize = fftSize / 2 + 1 // 1025
    static let maxTimeSeconds = 3.1
    static let maxPeaks = 255
    private static let ringSize = 256

    private static let hanningWindow: [Double] = (0..<fftSize).map { i in
        0.5 * (1.0 - cos(2.0 * .pi * Double(i) / Double(fftSize - 1)))
    }

    private static let crcTable: [UInt32] = (0..<256).map { i in
        var c = UInt32(i)
        for _ in 0..<8 {
            if (c & 1) != 0 {
                c = 0xEDB88320 ^ (c >> 1)
            } else {
                c >>= 1
            }
        }
        return c
    }

    static func crc32(_ data: [UInt8], offset: Int, length: Int) -> UInt32 {
        var crc: UInt32 = 0xFFFFFFFF
        for i in offset..<(offset + length) {
            let idx = Int((crc ^ UInt32(data[i])) & 0xFF)
            crc = crcTable[idx] ^ (crc >> 8)
        }
        return crc ^ 0xFFFFFFFF
    }

    static func bytesToInt16(_ pcm: Data) -> [Int16] {
        let count = pcm.count / 2
        return pcm.withUnsafeBytes { raw in
            guard let ptr = raw.baseAddress?.assumingMemoryBound(to: UInt8.self) else { return [] }
            var out = [Int16](repeating: 0, count: count)
            for i in 0..<count {
                let lo = UInt16(ptr[i * 2])
                let hi = UInt16(ptr[i * 2 + 1]) << 8
                out[i] = Int16(bitPattern: lo | hi)
            }
            return out
        }
    }

    static func resampleToMono16k(samples: [Int16], sampleRate inRate: Int, channels: Int) -> [Int16] {
        let mono: [Int16]
        if channels >= 2 {
            let frames = samples.count / channels
            var m = [Int16](repeating: 0, count: frames)
            for i in 0..<frames {
                var sum = 0
                for ch in 0..<channels {
                    sum += Int(samples[i * channels + ch])
                }
                m[i] = Int16(sum / channels)
            }
            mono = m
        } else {
            mono = samples
        }

        if inRate == sampleRate || mono.isEmpty { return mono }

        let ratio = Double(sampleRate) / Double(inRate)
        let outSize = Int(Double(mono.count) * ratio)
        var out = [Int16](repeating: 0, count: outSize)
        for i in 0..<outSize {
            let srcPos = Double(i) / ratio
            let srcIdx = Int(srcPos)
            let frac = srcPos - Double(srcIdx)
            let s0 = Double(mono[min(srcIdx, mono.count - 1)])
            let s1 = Double(mono[min(srcIdx + 1, mono.count - 1)])
            out[i] = Int16(max(-32768.0, min(32767.0, s0 + frac * (s1 - s0))))
        }
        return out
    }

    struct Peak {
        let fftPassNumber: Int
        let peakMagnitude: Int
        let correctedFrequencyBin: Int
    }

    final class SignatureGenerator {
        private var sampleRing = [Double](repeating: 0, count: fftSize)
        private var sampleRingPos = 0

        private var fftOutputs = [[Double]](repeating: [Double](repeating: 0, count: fftOutputSize), count: ringSize)
        private var fftOutPos = 0
        private var fftOutCount = 0

        private var spreadOutputs = [[Double]](repeating: [Double](repeating: 0, count: fftOutputSize), count: ringSize)
        private var spreadOutPos = 0
        private var spreadOutCount = 0

        private var peaks: [[Peak]] = [[], [], [], []]
        private var numberSamples = 0

        func generateSignature(monoSamples16k: [Int16]) -> Data {
            numberSamples = 0
            peaks = [[], [], [], []]
            sampleRing = [Double](repeating: 0, count: fftSize)
            sampleRingPos = 0
            fftOutputs = [[Double]](repeating: [Double](repeating: 0, count: fftOutputSize), count: ringSize)
            fftOutPos = 0
            fftOutCount = 0
            spreadOutputs = [[Double]](repeating: [Double](repeating: 0, count: fftOutputSize), count: ringSize)
            spreadOutPos = 0
            spreadOutCount = 0

            var offset = 0
            while offset + hopSize <= monoSamples16k.count {
                let totalPeaks = peaks[0].count + peaks[1].count + peaks[2].count + peaks[3].count
                if Double(numberSamples) / Double(sampleRate) >= maxTimeSeconds && totalPeaks >= maxPeaks {
                    break
                }

                for i in 0..<hopSize {
                    sampleRing[sampleRingPos] = Double(monoSamples16k[offset + i])
                    sampleRingPos = (sampleRingPos + 1) % fftSize
                }
                numberSamples += hopSize

                doFft()
                doPeakSpreading()
                if spreadOutCount >= 46 {
                    doPeakRecognition()
                }
                offset += hopSize
            }

            return encodeSignature()
        }

        private func doFft() {
            var real = [Double](repeating: 0, count: fftSize)
            var imag = [Double](repeating: 0, count: fftSize)
            for i in 0..<fftSize {
                real[i] = sampleRing[(sampleRingPos + i) % fftSize] * hanningWindow[i]
            }
            fft(&real, &imag)

            let scale = Double(1 << 17)
            var mags = [Double](repeating: 0, count: fftOutputSize)
            for i in 0..<fftOutputSize {
                let m = (real[i] * real[i] + imag[i] * imag[i]) / scale
                mags[i] = max(m, 1e-10)
            }
            fftOutputs[fftOutPos] = mags
            fftOutPos = (fftOutPos + 1) % ringSize
            fftOutCount += 1
        }

        private func doPeakSpreading() {
            let origin = fftOutputs[(fftOutPos - 1 + ringSize) % ringSize]
            var spread = origin
            for i in 0..<(fftOutputSize - 2) {
                spread[i] = max(spread[i], max(spread[i + 1], spread[i + 2]))
            }
            let offsets = [-1, -3, -6]
            for pos in 0..<fftOutputSize {
                var maxVal = spread[pos]
                for off in offsets {
                    let idx = (spreadOutPos + off + ringSize) % ringSize
                    spreadOutputs[idx][pos] = max(spreadOutputs[idx][pos], maxVal)
                    maxVal = max(spreadOutputs[idx][pos], maxVal)
                }
            }
            spreadOutputs[spreadOutPos] = spread
            spreadOutPos = (spreadOutPos + 1) % ringSize
            spreadOutCount += 1
        }

        private func doPeakRecognition() {
            let fftMinus46 = fftOutputs[(fftOutPos - 46 + ringSize) % ringSize]
            let spreadMinus49 = spreadOutputs[(spreadOutPos - 49 + ringSize) % ringSize]
            let spreadMinus53 = spreadOutputs[(spreadOutPos - 53 + ringSize) % ringSize]
            let spreadMinus45 = spreadOutputs[(spreadOutPos - 45 + ringSize) % ringSize]
            let neighborOffsets = [-10, -7, -4, -3, 1, 2, 5, 8]

            for binPos in 10..<min(1015, fftOutputSize - 1) {
                let val = fftMinus46[binPos]
                if val < 1.0 / 64.0 { continue }
                if val < spreadMinus49[max(0, binPos - 1)] { continue }

                var maxNeighbor = 0.0
                for off in neighborOffsets {
                    let idx = binPos + off
                    if idx >= 0 && idx < fftOutputSize {
                        maxNeighbor = max(maxNeighbor, spreadMinus49[idx])
                    }
                }
                if val <= maxNeighbor { continue }

                let prevBin = max(0, binPos - 1)
                var maxTimeNeighbor = maxNeighbor
                maxTimeNeighbor = max(maxTimeNeighbor, spreadMinus53[prevBin])
                maxTimeNeighbor = max(maxTimeNeighbor, spreadMinus45[prevBin])
                var off = 165
                while off <= 200 {
                    maxTimeNeighbor = max(maxTimeNeighbor, spreadOutputs[(spreadOutPos + off) % ringSize][prevBin])
                    off += 7
                }
                off = 214
                while off <= 250 {
                    maxTimeNeighbor = max(maxTimeNeighbor, spreadOutputs[(spreadOutPos + off) % ringSize][prevBin])
                    off += 7
                }
                if val <= maxTimeNeighbor { continue }

                let fftNumber = spreadOutCount - 46
                let peakMag = log(max(1.0 / 64.0, val)) * 1477.3 + 6144.0
                let peakMagBefore = log(max(1.0 / 64.0, fftMinus46[max(0, binPos - 1)])) * 1477.3 + 6144.0
                let peakMagAfter = log(max(1.0 / 64.0, fftMinus46[min(fftOutputSize - 1, binPos + 1)])) * 1477.3 + 6144.0

                let variation1 = peakMag * 2.0 - peakMagBefore - peakMagAfter
                let variation2 = variation1 != 0.0 ? (peakMagAfter - peakMagBefore) * 32.0 / variation1 : 0.0
                let correctedBin = Int(Double(binPos) * 64.0 + variation2)

                let freqHz = Double(correctedBin) * (Double(sampleRate) / 2.0 / 1024.0 / 64.0)
                let band: Int
                if freqHz < 250 { band = -1 }
                else if freqHz < 520 { band = 0 }
                else if freqHz < 1450 { band = 1 }
                else if freqHz < 3500 { band = 2 }
                else if freqHz <= 5500 { band = 3 }
                else { band = -1 }
                if band < 0 { continue }

                peaks[band].append(Peak(fftPassNumber: fftNumber, peakMagnitude: Int(peakMag), correctedFrequencyBin: correctedBin))
            }
        }

        private func encodeSignature() -> Data {
            var contentBytes: [UInt8] = []
            for band in 0...3 {
                let bandPeaks = peaks[band].sorted { $0.fftPassNumber < $1.fftPassNumber }
                if bandPeaks.isEmpty { continue }

                var peakBytes: [UInt8] = []
                var prevFftPass = 0
                for peak in bandPeaks {
                    let delta = peak.fftPassNumber - prevFftPass
                    if delta >= 255 {
                        peakBytes.append(0xFF)
                        appendIntLE(&peakBytes, Int32(truncatingIfNeeded: peak.fftPassNumber))
                        prevFftPass = peak.fftPassNumber
                    }
                    peakBytes.append(UInt8((peak.fftPassNumber - prevFftPass) & 0xFF))
                    appendShortLE(&peakBytes, Int16(truncatingIfNeeded: peak.peakMagnitude))
                    appendShortLE(&peakBytes, Int16(truncatingIfNeeded: peak.correctedFrequencyBin))
                    prevFftPass = peak.fftPassNumber
                }

                appendIntLE(&contentBytes, Int32(truncatingIfNeeded: 0x60030040 + band))
                appendIntLE(&contentBytes, Int32(truncatingIfNeeded: peakBytes.count))
                contentBytes.append(contentsOf: peakBytes)
                let pad = (4 - (peakBytes.count % 4)) % 4
                if pad > 0 { contentBytes.append(contentsOf: repeatElement(0, count: pad)) }
            }

            var result = [UInt8](repeating: 0, count: 48 + 8 + contentBytes.count)
            func putIntLE(_ offset: Int, _ val: UInt32) {
                result[offset] = UInt8(val & 0xFF)
                result[offset + 1] = UInt8((val >> 8) & 0xFF)
                result[offset + 2] = UInt8((val >> 16) & 0xFF)
                result[offset + 3] = UInt8((val >> 24) & 0xFF)
            }

            putIntLE(0, 0xCAFE2580)
            putIntLE(4, 0)
            putIntLE(8, UInt32(contentBytes.count + 8))
            putIntLE(12, 0x94119C00)
            putIntLE(28, UInt32(3 << 27))
            putIntLE(40, UInt32(numberSamples + Int(Double(sampleRate) * 0.24)))
            putIntLE(44, UInt32((15 << 19) + 0x40000))
            putIntLE(48, 0x40000000)
            putIntLE(52, UInt32(contentBytes.count + 8))
            for i in 0..<contentBytes.count {
                result[56 + i] = contentBytes[i]
            }

            let crc = crc32(result, offset: 8, length: result.count - 8)
            putIntLE(4, crc)
            return Data(result)
        }

        private func appendShortLE(_ arr: inout [UInt8], _ v: Int16) {
            let u = UInt16(bitPattern: v)
            arr.append(UInt8(u & 0xFF))
            arr.append(UInt8((u >> 8) & 0xFF))
        }

        private func appendIntLE(_ arr: inout [UInt8], _ v: Int32) {
            let u = UInt32(bitPattern: v)
            arr.append(UInt8(u & 0xFF))
            arr.append(UInt8((u >> 8) & 0xFF))
            arr.append(UInt8((u >> 16) & 0xFF))
            arr.append(UInt8((u >> 24) & 0xFF))
        }

        private func fft(_ real: inout [Double], _ imag: inout [Double]) {
            let n = real.count
            var j = 0
            for i in 0..<n {
                if j > i {
                    real.swapAt(i, j)
                    imag.swapAt(i, j)
                }
                var m = n / 2
                while m >= 1 && j >= m {
                    j -= m
                    m /= 2
                }
                j += m
            }
            var step = 1
            while step < n {
                let halfStep = step
                step *= 2
                let angle = -.pi / Double(halfStep)
                let wR = cos(angle)
                let wI = sin(angle)
                var curR = 1.0
                var curI = 0.0
                for m in 0..<halfStep {
                    var i = m
                    while i < n {
                        let k = i + halfStep
                        let tR = curR * real[k] - curI * imag[k]
                        let tI = curR * imag[k] + curI * real[k]
                        real[k] = real[i] - tR
                        imag[k] = imag[i] - tI
                        real[i] += tR
                        imag[i] += tI
                        i += step
                    }
                    let tmp = curR
                    curR = curR * wR - curI * wI
                    curI = tmp * wI + curI * wR
                }
            }
        }
    }

    static func recognise(signature: Data, numSamples: Int, endpoint: String = "https://amp.shazam.com/discovery/v5/en/IN/android/-/tag") async -> Data? {
        let uuid1 = UUID().uuidString.uppercased()
        let uuid2 = UUID().uuidString.uppercased()
        guard let url = URL(string: "\(endpoint)/\(uuid1)/\(uuid2)?sync=true&webv3=true&sampling=true&connected=&shazamapiversion=v3&sharehub=true&video=v3") else {
            return nil
        }

        let sampleMs = Int(Double(numSamples) / Double(sampleRate) * 1000.0)
        let payload: [String: Any] = [
            "signature": [
                "uri": "data:audio/vnd.shazam.sig;base64,\(signature.base64EncodedString())",
                "samplems": sampleMs,
            ],
            "timestamp": Int64(Date().timeIntervalSince1970 * 1000.0),
            "context": [String: Any](),
            "geolocation": [String: Any](),
        ]
        guard let body = try? JSONSerialization.data(withJSONObject: payload) else { return nil }

        var req = URLRequest(url: url, timeoutInterval: 10)
        req.httpMethod = "POST"
        req.httpBody = body
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("en_US", forHTTPHeaderField: "Content-Language")

        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            if let http = resp as? HTTPURLResponse, http.statusCode == 200 {
                return data
            }
        } catch {}
        return nil
    }
}
