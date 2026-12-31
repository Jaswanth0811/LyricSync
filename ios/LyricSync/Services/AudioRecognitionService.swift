import AVFoundation
import Foundation

enum RecognitionOutcome {
    case matched(TrackItem)
    case noMatch
    case error(String)
}

final class AudioRecognitionService {
    private var engine: AVAudioEngine?
    private var previewPlayer: AVPlayer?
    private var previewTimeObserver: Any?
    private var previewEndObserver: NSObjectProtocol?
    private var loadedPreviewUrl: String?
    private let bufferLock = NSLock()
    private var collectedSamples: [Int16] = []
    private var isCancelled = false

    func cancel() {
        isCancelled = true
        stopEngine()
    }

    private func stopEngine() {
        if let eng = engine {
            eng.inputNode.removeTap(onBus: 0)
            eng.stop()
            engine = nil
        }
    }

    func playPreview(
        urlString: String,
        onState: @escaping (_ isPlaying: Bool, _ posMs: Int, _ durMs: Int) -> Void
    ) {
        if loadedPreviewUrl == urlString, let player = previewPlayer {
            if player.rate > 0 {
                player.pause()
                let pos = Int((player.currentTime().seconds.isFinite ? player.currentTime().seconds : 0) * 1000)
                let dur = Int((player.currentItem?.duration.seconds.isFinite == true ? (player.currentItem?.duration.seconds ?? 30) : 30) * 1000)
                onState(false, max(0, pos), max(1000, dur))
            } else {
                try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
                try? AVAudioSession.sharedInstance().setActive(true)
                if let durSec = player.currentItem?.duration.seconds, durSec.isFinite,
                   player.currentTime().seconds >= durSec - 0.25 {
                    player.seek(to: .zero)
                }
                player.play()
                let pos = Int((player.currentTime().seconds.isFinite ? player.currentTime().seconds : 0) * 1000)
                let dur = Int((player.currentItem?.duration.seconds.isFinite == true ? (player.currentItem?.duration.seconds ?? 30) : 30) * 1000)
                onState(true, max(0, pos), max(1000, dur))
            }
            return
        }

        stopPreview()
        guard let url = URL(string: urlString), !urlString.isEmpty else { return }
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
        try? AVAudioSession.sharedInstance().setActive(true)

        let player = AVPlayer(url: url)
        loadedPreviewUrl = urlString
        previewPlayer = player

        let interval = CMTime(seconds: 0.05, preferredTimescale: 600)
        previewTimeObserver = player.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak player] time in
            guard let player else { return }
            let pos = time.seconds.isFinite ? max(0, Int(time.seconds * 1000)) : 0
            let durSec = player.currentItem?.duration.seconds ?? 30
            let dur = durSec.isFinite && durSec > 0 ? Int(durSec * 1000) : 30_000
            onState(player.rate > 0, pos, dur)
        }

        previewEndObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: player.currentItem,
            queue: .main
        ) { [weak player] _ in
            let durSec = player?.currentItem?.duration.seconds ?? 30
            let dur = durSec.isFinite && durSec > 0 ? Int(durSec * 1000) : 30_000
            onState(false, dur, dur)
        }

        player.play()
        onState(true, 0, 30_000)
    }

    func seekPreview(toMs ms: Int) {
        guard let player = previewPlayer else { return }
        let target = CMTime(seconds: max(0, Double(ms) / 1000.0), preferredTimescale: 600)
        player.seek(to: target, toleranceBefore: .zero, toleranceAfter: .zero)
    }

    func stopPreview() {
        if let obs = previewTimeObserver, let player = previewPlayer {
            player.removeTimeObserver(obs)
        }
        previewTimeObserver = nil
        if let endObs = previewEndObserver {
            NotificationCenter.default.removeObserver(endObs)
            previewEndObserver = nil
        }
        previewPlayer?.pause()
        previewPlayer = nil
        loadedPreviewUrl = nil
    }

    func listenAndRecognize(
        engineType: RecognitionEngine,
        auddApiToken: String,
        maxSeconds: Int = 11,
        isResync: Bool = false,
        onAmplitude: @escaping (Float) -> Void,
        onPhase: @escaping (String) -> Void
    ) async -> RecognitionOutcome {
        isCancelled = false
        stopPreview()

        let permitted = await requestMicrophonePermission()
        guard permitted else {
            return .error("Microphone permission is required. Enable it in iPhone Settings.")
        }

        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.record, mode: .measurement, options: [.duckOthers])
            try session.setActive(true)
        } catch {
            return .error("Could not configure audio session: \(error.localizedDescription)")
        }

        let audioEngine = AVAudioEngine()
        let inputNode = audioEngine.inputNode
        let inputFormat = inputNode.outputFormat(forBus: 0)
        guard inputFormat.sampleRate > 0, inputFormat.channelCount > 0 else {
            return .error("Microphone unavailable on this device.")
        }

        guard let targetFormat = AVAudioFormat(
            commonFormat: .pcmFormatInt16,
            sampleRate: Double(Songprint.sampleRate),
            channels: 1,
            interleaved: true
        ), let converter = AVAudioConverter(from: inputFormat, to: targetFormat) else {
            return .error("Could not initialize audio converter.")
        }

        bufferLock.lock()
        collectedSamples.removeAll(keepingCapacity: true)
        bufferLock.unlock()

        inputNode.installTap(onBus: 0, bufferSize: 4096, format: inputFormat) { [weak self] buffer, _ in
            guard let self else { return }
            let ratio = targetFormat.sampleRate / inputFormat.sampleRate
            let frameCap = AVAudioFrameCount(Double(buffer.frameLength) * ratio) + 16
            guard let outBuf = AVAudioPCMBuffer(pcmFormat: targetFormat, frameCapacity: frameCap) else { return }

            var consumed = false
            var convError: NSError?
            let status = converter.convert(to: outBuf, error: &convError) { _, outStatus in
                if consumed {
                    outStatus.pointee = .noDataNow
                    return nil
                }
                consumed = true
                outStatus.pointee = .haveData
                return buffer
            }
            if status != .error, convError == nil, let chPtr = outBuf.int16ChannelData?[0] {
                let count = Int(outBuf.frameLength)
                var sumSq: Double = 0
                var chunk = [Int16](repeating: 0, count: count)
                for i in 0..<count {
                    let s = chPtr[i]
                    chunk[i] = s
                    let norm = Double(s) / 32768.0
                    sumSq += norm * norm
                }
                let rms = count > 0 ? sqrt(sumSq / Double(count)) : 0
                let level = Float(min(1.0, rms * 5.0))
                self.bufferLock.lock()
                self.collectedSamples.append(contentsOf: chunk)
                self.bufferLock.unlock()
                DispatchQueue.main.async { onAmplitude(level) }
            }
        }

        do {
            audioEngine.prepare()
            try audioEngine.start()
            self.engine = audioEngine
        } catch {
            stopEngine()
            return .error("Could not start microphone: \(error.localizedDescription)")
        }

        let startDate = Date()
        DispatchQueue.main.async { onPhase("Listening for music") }

        let target1 = Songprint.sampleRate * (isResync ? 3 : 4)
        let target2 = Songprint.sampleRate * (isResync ? 5 : 7)
        let targetMax = Songprint.sampleRate * maxSeconds
        var tried1 = false
        var tried2 = false

        defer {
            stopEngine()
            DispatchQueue.main.async { onAmplitude(0) }
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        }

        while !isCancelled {
            try? await Task.sleep(nanoseconds: 180_000_000)
            if isCancelled { return .noMatch }

            bufferLock.lock()
            let snapshot = collectedSamples
            bufferLock.unlock()

            if engineType == .shazamFree {
                if !tried1 && snapshot.count >= target1 {
                    tried1 = true
                    DispatchQueue.main.async { onPhase("Searching...") }
                    let outcome = await recognizeWithShazam(samples: snapshot, startDate: startDate)
                    if case .matched = outcome { return outcome }
                    DispatchQueue.main.async { onPhase("Still listening...") }
                } else if !tried2 && snapshot.count >= target2 {
                    tried2 = true
                    DispatchQueue.main.async { onPhase("Expanding search...") }
                    let outcome = await recognizeWithShazam(samples: snapshot, startDate: startDate)
                    if case .matched = outcome { return outcome }
                    DispatchQueue.main.async { onPhase("Last chance...") }
                }
            }

            if snapshot.count >= targetMax {
                DispatchQueue.main.async { onPhase("Identifying...") }
                return engineType == .shazamFree
                    ? await recognizeWithShazam(samples: snapshot, startDate: startDate)
                    : await recognizeWithAudD(samples: snapshot, apiToken: auddApiToken)
            }
        }
        return .noMatch
    }

    private func requestMicrophonePermission() async -> Bool {
        await withCheckedContinuation { cont in
            AVAudioApplication.requestRecordPermission { granted in
                cont.resume(returning: granted)
            }
        }
    }

    private func recognizeWithShazam(samples: [Int16], startDate: Date) async -> RecognitionOutcome {
        guard samples.count >= Songprint.sampleRate * 2 else { return .noMatch }
        let windowSize = min(samples.count, Songprint.sampleRate * 6)
        let startIndex = samples.count - windowSize
        let window = Array(samples[startIndex..<samples.count])
        let offsetSec = Double(startIndex) / Double(Songprint.sampleRate)
        let anchorDate = startDate.addingTimeInterval(offsetSec)

        let generator = Songprint.SignatureGenerator()
        let sig = generator.generateSignature(monoSamples16k: window)
        guard let data = await Songprint.recognise(signature: sig, numSamples: window.count) else {
            return .noMatch
        }
        guard let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              let matches = json["matches"] as? [[String: Any]], !matches.isEmpty,
              let trackObj = json["track"] as? [String: Any],
              let title = trackObj["title"] as? String, !title.isEmpty else {
            return .noMatch
        }
        let artist = trackObj["subtitle"] as? String ?? ""
        let images = trackObj["images"] as? [String: Any]
        let art = (images?["coverarthq"] as? String)
            ?? (images?["coverart"] as? String)
            ?? (images?["background"] as? String)
            ?? ""
        let isrc = trackObj["isrc"] as? String ?? ""
        let genre = (trackObj["genres"] as? [String: Any])?["primary"] as? String ?? ""
        let shareHref = (trackObj["share"] as? [String: Any])?["href"] as? String ?? ""
        let offset = (matches[0]["offset"] as? NSNumber)?.doubleValue ?? 0.0

        var album = ""
        var releaseDate = ""
        if let sections = trackObj["sections"] as? [[String: Any]] {
            for sec in sections where (sec["type"] as? String) == "SONG" {
                if let meta = sec["metadata"] as? [[String: Any]] {
                    for m in meta {
                        switch (m["title"] as? String)?.lowercased() {
                        case "album": album = m["text"] as? String ?? album
                        case "released": releaseDate = m["text"] as? String ?? releaseDate
                        default: break
                        }
                    }
                }
            }
        }

        var previewUrl = ""
        if let actions = (trackObj["hub"] as? [String: Any])?["actions"] as? [[String: Any]] {
            for a in actions {
                if (a["type"] as? String) == "uri", let uri = a["uri"] as? String, uri.hasSuffix(".m4a") {
                    previewUrl = uri
                    break
                }
            }
        }

        var track = TrackItem(
            id: "shazam_\((trackObj["key"] as? String) ?? "\(title)_\(artist)")",
            title: title,
            artist: artist,
            album: album,
            artworkUrl: art,
            previewUrl: previewUrl,
            genre: genre,
            releaseDate: releaseDate,
            isrc: isrc,
            shazamUrl: shareHref,
            recognizedAtMs: Int64(Date().timeIntervalSince1970 * 1000),
            recognizedOffsetSec: offset,
            recognizedAnchorDate: anchorDate,
            isLiveCapture: true
        )
        track = await SongInfoService.enrichFromItunes(track)
        return .matched(track)
    }

    private func recognizeWithAudD(samples: [Int16], apiToken: String) async -> RecognitionOutcome {
        let token = apiToken.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !token.isEmpty else {
            return .error("Add your AudD API token in Settings or switch back to Shazam Fingerprint (Free).")
        }
        let wav = wrapAsWav(samples: samples, sampleRate: Songprint.sampleRate)
        let boundary = "Boundary-\(UUID().uuidString)"
        guard let url = URL(string: "https://api.audd.io/") else { return .error("Invalid AudD URL.") }
        var req = URLRequest(url: url, timeoutInterval: 14)
        req.httpMethod = "POST"
        req.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")

        var body = Data()
        body.append("--\(boundary)\r\nContent-Disposition: form-data; name=\"api_token\"\r\n\r\n\(token)\r\n".data(using: .utf8)!)
        body.append("--\(boundary)\r\nContent-Disposition: form-data; name=\"return\"\r\n\r\napple_music,spotify\r\n".data(using: .utf8)!)
        body.append("--\(boundary)\r\nContent-Disposition: form-data; name=\"file\"; filename=\"sample.wav\"\r\nContent-Type: audio/wav\r\n\r\n".data(using: .utf8)!)
        body.append(wav)
        body.append("\r\n--\(boundary)--\r\n".data(using: .utf8)!)
        req.httpBody = body

        do {
            let (data, _) = try await URLSession.shared.data(for: req)
            guard let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
                return .error("Invalid AudD response.")
            }
            if (json["status"] as? String) != "success" {
                let err = (json["error"] as? [String: Any])?["error_message"] as? String ?? "AudD recognition failed."
                return .error(err)
            }
            guard let result = json["result"] as? [String: Any],
                  let title = result["title"] as? String, !title.isEmpty else {
                return .noMatch
            }
            let artist = result["artist"] as? String ?? ""
            let apple = result["apple_music"] as? [String: Any]
            let artTpl = (apple?["artwork"] as? [String: Any])?["url"] as? String ?? ""
            let art = artTpl.replacingOccurrences(of: "{w}", with: "800").replacingOccurrences(of: "{h}", with: "800")
            let preview = ((apple?["previews"] as? [[String: Any]])?.first?["url"] as? String) ?? ""
            var track = TrackItem(
                id: "audd_\((result["song_link"] as? String) ?? "\(title)_\(artist)")",
                title: title,
                artist: artist,
                album: result["album"] as? String ?? "",
                artworkUrl: art,
                previewUrl: preview,
                releaseDate: result["release_date"] as? String ?? "",
                appleMusicUrl: apple?["url"] as? String ?? "",
                shazamUrl: result["song_link"] as? String ?? "",
                isLiveCapture: true
            )
            track = await SongInfoService.enrichFromItunes(track)
            return .matched(track)
        } catch {
            return .error(error.localizedDescription)
        }
    }

    private func wrapAsWav(samples: [Int16], sampleRate: Int) -> Data {
        let dataSize = UInt32(samples.count * 2)
        var d = Data()
        func append(_ s: String) { d.append(s.data(using: .ascii)!) }
        func appendLE32(_ v: UInt32) { var x = v.littleEndian; d.append(Data(bytes: &x, count: 4)) }
        func appendLE16(_ v: UInt16) { var x = v.littleEndian; d.append(Data(bytes: &x, count: 2)) }
        append("RIFF"); appendLE32(36 + dataSize); append("WAVE")
        append("fmt "); appendLE32(16); appendLE16(1); appendLE16(1)
        appendLE32(UInt32(sampleRate)); appendLE32(UInt32(sampleRate * 2))
        appendLE16(2); appendLE16(16)
        append("data"); appendLE32(dataSize)
        samples.forEach { appendLE16(UInt16(bitPattern: $0)) }
        return d
    }
}
