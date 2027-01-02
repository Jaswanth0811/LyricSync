import Foundation

enum LyricsService {
    private static let userAgent = "LyricSync-iOS/1.0.5.1 (https://github.com/Jaswanth0811/LyricSync; iOS)"

    static func fetchBestLyrics(
        track: TrackItem,
        settings: AppSettings,
        forcedSource: LyricsSourceId? = nil,
        onProgress: @escaping (LyricsSourceId, [LyricsSourceId: LyricsResult]) -> Void
    ) async -> (best: LyricsResult?, all: [LyricsSourceId: LyricsResult]) {
        var found: [LyricsSourceId: LyricsResult] = [:]
        if let forcedSource {
            onProgress(forcedSource, found)
            let cached = StorageService.shared.loadCachedLyrics(trackKey: track.cacheKey, source: forcedSource)
            let res: LyricsResult?
            if let cached {
                res = cached
            } else {
                res = await fetch(source: forcedSource, track: track, betterLyricsKey: settings.betterLyricsApiKey)
            }
            if let res {
                StorageService.shared.saveCachedLyrics(trackKey: track.cacheKey, source: forcedSource, result: res)
                found[forcedSource] = res
            }
            return (res, found)
        }

        let ordered = settings.lyricsSources.filter { $0.enabled }.map { $0.source }
        for src in ordered {
            onProgress(src, found)
            let cached = StorageService.shared.loadCachedLyrics(trackKey: track.cacheKey, source: src)
            let res: LyricsResult?
            if let cached {
                res = cached
            } else if let fetched = await fetch(source: src, track: track, betterLyricsKey: settings.betterLyricsApiKey) {
                StorageService.shared.saveCachedLyrics(trackKey: track.cacheKey, source: src, result: fetched)
                res = fetched
            } else {
                res = nil
            }
            if let res {
                found[src] = res
                onProgress(src, found)
                if settings.prioritizeSyllableLyrics && res.timingType == .syllable {
                    return (res, found)
                }
                if !settings.prioritizeSyllableLyrics && res.timingType != .plain {
                    return (res, found)
                }
            }
        }

        let best = found.values.sorted { lhs, rhs in
            rank(lhs.timingType) > rank(rhs.timingType)
        }.first
        return (best, found)
    }

    private static func rank(_ t: LyricTimingType) -> Int {
        switch t {
        case .syllable: return 3
        case .line: return 2
        case .plain: return 1
        }
    }

    static func fetch(source: LyricsSourceId, track: TrackItem, betterLyricsKey: String) async -> LyricsResult? {
        switch source {
        case .betterLyricsPortato: return await fetchBetterLyrics(track: track, path: "/qq/getLyrics", source: source, label: "BetterLyrics Portato", apiKey: betterLyricsKey)
        case .betterLyrics: return await fetchBetterLyrics(track: track, path: "/getLyrics", source: source, label: "BetterLyrics", apiKey: betterLyricsKey)
        case .lrcRed: return await fetchLrcRed(track: track)
        case .biniLyrics: return await fetchBiniLyrics(track: track)
        case .lyricsPlus: return await fetchLyricsPlus(track: track)
        case .unison: return await fetchUnison(track: track)
        case .kugou: return await fetchKuGou(track: track)
        case .lrclib: return await fetchLrcLib(track: track)
        case .genius: return await fetchGenius(track: track)
        }
    }

    private static func primaryArtist(_ full: String) -> String {
        let seps = [",", "&", " feat.", " ft.", " x ", " X "]
        var s = full
        for sep in seps {
            if let r = s.range(of: sep, options: .caseInsensitive) {
                s = String(s[..<r.lowerBound])
            }
        }
        return s.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func enc(_ s: String) -> String {
        s.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? s
    }

    private static func getString(_ urlStr: String, headers: [String: String] = [:]) async -> String? {
        guard let url = URL(string: urlStr) else { return nil }
        var req = URLRequest(url: url, timeoutInterval: 8)
        req.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        headers.forEach { req.setValue($1, forHTTPHeaderField: $0) }
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse, (200..<300).contains(http.statusCode),
              let text = String(data: data, encoding: .utf8), !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return nil
        }
        return text
    }

    private static func fetchBetterLyrics(track: TrackItem, path: String, source: LyricsSourceId, label: String, apiKey: String) async -> LyricsResult? {
        let headers = apiKey.trimmingCharacters(in: .whitespaces).isEmpty ? [:] : ["X-API-Key": apiKey.trimmingCharacters(in: .whitespaces)]
        let s = enc(track.title)
        let a = enc(primaryArtist(track.artist))
        let d = track.durationMs > 0 ? "&d=\(track.durationMs / 1000)" : ""
        for host in ["https://api.betterlyrics.org", "https://lyrics-api.boidu.dev"] {
            if let body = await getString("\(host)\(path)?s=\(s)&a=\(a)\(d)", headers: headers),
               let parsed = parseGenericPayload(body, source: source, label: label, url: "https://betterlyrics.org") {
                return parsed
            }
        }
        return nil
    }

    private static func fetchLrcRed(track: TrackItem) async -> LyricsResult? {
        guard !track.isrc.isEmpty else { return nil }
        let url = "https://lrc.red/s/\(enc(track.isrc)).ttml"
        guard let xml = await getString(url) else { return nil }
        return parseTTML(xml, source: .lrcRed, label: "lrc.red", url: "https://lrc.red/s/\(track.isrc)")
    }

    private static func fetchBiniLyrics(track: TrackItem) async -> LyricsResult? {
        let url = "https://lyrics-api.binimum.org/getLyrics?title=\(enc(track.title))&artist=\(enc(primaryArtist(track.artist)))"
        guard let body = await getString(url) else { return nil }
        return parseGenericPayload(body, source: .biniLyrics, label: "BiniLyrics", url: "https://binimum.org")
    }

    private static func fetchLyricsPlus(track: TrackItem) async -> LyricsResult? {
        let t = enc(track.title), a = enc(primaryArtist(track.artist))
        let d = track.durationMs > 0 ? "&duration=\(track.durationMs / 1000)" : ""
        for host in ["https://lyricsplus.binimum.org", "https://lyricsplus.atomix.one"] {
            if let body = await getString("\(host)/v2/lyrics/get?title=\(t)&artist=\(a)\(d)"),
               let parsed = parseLyricsPlusJSON(body) {
                return parsed
            }
        }
        return nil
    }

    private static func fetchUnison(track: TrackItem) async -> LyricsResult? {
        let s = enc(track.title), a = enc(primaryArtist(track.artist))
        for host in ["https://unison.betterlyrics.org", "https://unison.boidu.dev"] {
            if let body = await getString("\(host)/getLyrics?s=\(s)&a=\(a)"),
               let parsed = parseGenericPayload(body, source: .unison, label: "Unison", url: "https://unison.betterlyrics.org") {
                return parsed
            }
        }
        return nil
    }

    private static func fetchKuGou(track: TrackItem) async -> LyricsResult? {
        let kw = enc("\(track.title) \(primaryArtist(track.artist))")
        let dur = max(0, track.durationMs)
        guard let sBody = await getString("https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=\(kw)&duration=\(dur)"),
              let data = sBody.data(using: .utf8),
              let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              let candidates = json["candidates"] as? [[String: Any]],
              let first = candidates.first,
              let id = first["id"],
              let accessKey = first["accesskey"] as? String else { return nil }
        guard let dBody = await getString("https://lyrics.kugou.com/download?ver=1&client=pc&id=\(id)&accesskey=\(enc(accessKey))&fmt=lrc&charset=utf8"),
              let dData = dBody.data(using: .utf8),
              let dJson = (try? JSONSerialization.jsonObject(with: dData)) as? [String: Any],
              let b64 = dJson["content"] as? String,
              let raw = Data(base64Encoded: b64),
              let lrc = String(data: raw, encoding: .utf8) else { return nil }
        return parseLRC(lrc, source: .kugou, label: "KuGou", url: "https://kugou.com")
    }

    private static func fetchLrcLib(track: TrackItem) async -> LyricsResult? {
        let a = enc(primaryArtist(track.artist)), t = enc(track.title)
        let d = track.durationMs > 0 ? "&duration=\(track.durationMs / 1000)" : ""
        let urls = [
            "https://lrclib.net/api/get?artist_name=\(a)&track_name=\(t)\(d)",
            "https://lrclib.net/api/search?q=\(enc("\(track.title) \(primaryArtist(track.artist))"))",
        ]
        for url in urls {
            guard let body = await getString(url), let data = body.data(using: .utf8) else { continue }
            let obj: [String: Any]?
            if let dict = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] {
                obj = dict
            } else if let arr = (try? JSONSerialization.jsonObject(with: data)) as? [[String: Any]] {
                obj = arr.first { ($0["syncedLyrics"] as? String)?.isEmpty == false } ?? arr.first
            } else { obj = nil }
            if let synced = obj?["syncedLyrics"] as? String, !synced.isEmpty,
               let parsed = parseLRC(synced, source: .lrclib, label: "LRCLIB", url: "https://lrclib.net") {
                return parsed
            }
            if let plain = obj?["plainLyrics"] as? String, !plain.isEmpty,
               let parsed = parsePlain(plain, source: .lrclib, label: "LRCLIB", url: "https://lrclib.net") {
                return parsed
            }
        }
        return nil
    }

    private static func fetchGenius(track: TrackItem) async -> LyricsResult? {
        let q = enc("\(track.title) \(primaryArtist(track.artist))")
        guard let body = await getString("https://genius.com/api/search/multi?q=\(q)"),
              let data = body.data(using: .utf8),
              let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              let sections = (json["response"] as? [String: Any])?["sections"] as? [[String: Any]] else { return nil }
        for sec in sections where (sec["type"] as? String) == "song" {
            if let hit = (sec["hits"] as? [[String: Any]])?.first,
               let res = hit["result"] as? [String: Any],
               let songUrl = res["url"] as? String,
               let html = await getString(songUrl) {
                let extracted = extractGeniusLyrics(html: html)
                if !extracted.isEmpty {
                    return parsePlain(extracted, source: .genius, label: "Genius", url: songUrl)
                }
            }
        }
        return nil
    }

    private static func extractGeniusLyrics(html: String) -> String {
        guard let regex = try? NSRegularExpression(pattern: "<div[^>]*data-lyrics-container=\"true\"[^>]*>(.*?)</div>", options: [.dotMatchesLineSeparators]) else { return "" }
        let ns = html as NSString
        let matches = regex.matches(in: html, range: NSRange(location: 0, length: ns.length))
        let raw = matches.map { ns.substring(with: $0.range(at: 1)) }.joined(separator: "\n")
        return raw
            .replacingOccurrences(of: "<br\\s*/?>", with: "\n", options: .regularExpression)
            .replacingOccurrences(of: "<[^>]+>", with: "", options: .regularExpression)
            .replacingOccurrences(of: "&amp;", with: "&")
            .replacingOccurrences(of: "&#x27;", with: "'")
            .replacingOccurrences(of: "&quot;", with: "\"")
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func parseGenericPayload(_ body: String, source: LyricsSourceId, label: String, url: String) -> LyricsResult? {
        let trimmed = body.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.hasPrefix("<") {
            return parseTTML(trimmed, source: source, label: label, url: url)
        }
        guard let data = trimmed.data(using: .utf8),
              let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
            return parseLRC(trimmed, source: source, label: label, url: url)
        }
        let payload = (json["ttml"] as? String) ?? (json["lyrics"] as? String) ?? ""
        if payload.trimmingCharacters(in: .whitespaces).hasPrefix("<") {
            return parseTTML(payload, source: source, label: label, url: url)
        }
        if !payload.isEmpty {
            return parseLRC(payload, source: source, label: label, url: url) ?? parsePlain(payload, source: source, label: label, url: url)
        }
        return nil
    }

    private static func parseLyricsPlusJSON(_ body: String) -> LyricsResult? {
        guard let data = body.data(using: .utf8),
              let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              let arr = json["lyrics"] as? [[String: Any]], !arr.isEmpty else { return nil }
        var lines: [LyricLine] = []
        var hasSyllables = false
        for (idx, obj) in arr.enumerated() {
            let start = (obj["time"] as? NSNumber)?.intValue ?? 0
            let dur = (obj["duration"] as? NSNumber)?.intValue ?? 3000
            let text = obj["text"] as? String ?? ""
            var words: [LyricWord] = []
            if let sylls = obj["syllabus"] as? [[String: Any]] {
                for s in sylls {
                    let wt = s["text"] as? String ?? ""
                    let ws = (s["time"] as? NSNumber)?.intValue ?? start
                    let wd = (s["duration"] as? NSNumber)?.intValue ?? 250
                    if !wt.isEmpty { words.append(LyricWord(text: wt, startMs: ws, endMs: ws + wd)) }
                }
            }
            if !words.isEmpty { hasSyllables = true }
            lines.append(LyricLine(id: "lp_\(idx)_\(start)", startMs: start, endMs: start + dur, text: text, words: words))
        }
        return LyricsResult(
            source: .lyricsPlus,
            attributionLabel: "LyricsPlus",
            attributionUrl: "https://lyricsplus.binimum.org",
            timingType: hasSyllables ? .syllable : .line,
            lines: lines
        )
    }

    // MARK: - TTML Parser (Supports Apple Music / BetterLyrics syllable <span>s)
    static func parseTTML(_ xml: String, source: LyricsSourceId, label: String, url: String) -> LyricsResult? {
        guard let data = xml.data(using: .utf8) else { return nil }
        let delegate = TTMLParserDelegate()
        let parser = XMLParser(data: data)
        parser.delegate = delegate
        parser.parse()
        guard !delegate.lines.isEmpty else { return nil }
        let hasSyllables = delegate.lines.contains { !$0.words.isEmpty }
        return LyricsResult(
            source: source,
            attributionLabel: label,
            attributionUrl: url,
            timingType: hasSyllables ? .syllable : .line,
            lines: delegate.lines
        )
    }

    // MARK: - LRC / Enhanced LRC Parser
    static func parseLRC(_ lrc: String, source: LyricsSourceId, label: String, url: String) -> LyricsResult? {
        let pattern = #"\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?\](.*)"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return nil }
        var rawLines: [(Int, String)] = []
        for raw in lrc.components(separatedBy: .newlines) {
            let ns = raw as NSString
            guard let m = regex.firstMatch(in: raw, range: NSRange(location: 0, length: ns.length)) else { continue }
            let minVal = Int(ns.substring(with: m.range(at: 1))) ?? 0
            let secVal = Int(ns.substring(with: m.range(at: 2))) ?? 0
            let fracStr = m.range(at: 3).location != NSNotFound ? ns.substring(with: m.range(at: 3)) : "0"
            let msVal: Int
            if fracStr.count == 1 { msVal = (Int(fracStr) ?? 0) * 100 }
            else if fracStr.count == 2 { msVal = (Int(fracStr) ?? 0) * 10 }
            else { msVal = Int(fracStr.prefix(3)) ?? 0 }
            let startMs = minVal * 60_000 + secVal * 1_000 + msVal
            let text = ns.substring(with: m.range(at: 4)).trimmingCharacters(in: .whitespaces)
            rawLines.append((startMs, text))
        }
        guard !rawLines.isEmpty else { return nil }
        rawLines.sort { $0.0 < $1.0 }
        var lines: [LyricLine] = []
        for (i, pair) in rawLines.enumerated() {
            let endMs = i + 1 < rawLines.count ? max(pair.0 + 400, rawLines[i + 1].0) : pair.0 + 4000
            let clean = pair.1.replacingOccurrences(of: #"<\d{1,2}:\d{2}(?:\.\d{1,3})?>"#, with: "", options: .regularExpression)
            lines.append(LyricLine(id: "lrc_\(i)_\(pair.0)", startMs: pair.0, endMs: endMs, text: clean))
        }
        return LyricsResult(source: source, attributionLabel: label, attributionUrl: url, timingType: .line, lines: lines)
    }

    static func parsePlain(_ text: String, source: LyricsSourceId, label: String, url: String) -> LyricsResult? {
        let rows = text.components(separatedBy: .newlines).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        guard !rows.isEmpty else { return nil }
        let lines = rows.enumerated().map { idx, t in
            LyricLine(id: "pl_\(idx)", startMs: idx * 3500, endMs: (idx + 1) * 3500, text: t)
        }
        return LyricsResult(source: source, attributionLabel: label, attributionUrl: url, timingType: .plain, lines: lines)
    }

    // MARK: - Romanization & Translation (Chunked POST + fallback endpoints)
    private static func formEncode(_ s: String) -> String {
        var allowed = CharacterSet.alphanumerics
        allowed.insert(charactersIn: "-._*")
        return s.addingPercentEncoding(withAllowedCharacters: allowed)?
            .replacingOccurrences(of: "%20", with: "+") ?? s
    }

    private static func postForm(_ urlStr: String, text: String) async -> String? {
        guard let url = URL(string: urlStr) else { return nil }
        var req = URLRequest(url: url, timeoutInterval: 10)
        req.httpMethod = "POST"
        req.setValue("Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148 Safari/604.1", forHTTPHeaderField: "User-Agent")
        req.setValue("application/x-www-form-urlencoded; charset=utf-8", forHTTPHeaderField: "Content-Type")
        req.httpBody = "q=\(formEncode(text))".data(using: .utf8)
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse, (200..<300).contains(http.statusCode),
              let body = String(data: data, encoding: .utf8),
              !body.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return nil
        }
        return body
    }

    private static func chunkLines(_ lines: [String], maxChars: Int = 700) -> [[String]] {
        var chunks: [[String]] = []
        var cur: [String] = []
        var len = 0
        for line in lines {
            if !cur.isEmpty && len + line.count + 1 > maxChars {
                chunks.append(cur)
                cur = []
                len = 0
            }
            cur.append(line)
            len += line.count + 1
        }
        if !cur.isEmpty { chunks.append(cur) }
        return chunks
    }

    private static func parseGoogleSingleText(_ body: String, romanize: Bool) -> String? {
        guard let data = body.data(using: .utf8),
              let arr = (try? JSONSerialization.jsonObject(with: data)) as? [Any],
              let first = arr.first as? [Any] else { return nil }
        var out = ""
        for item in first {
            guard let sub = item as? [Any] else { continue }
            if romanize {
                if sub.count >= 4, let r = sub[3] as? String, !r.isEmpty { out += r }
                else if sub.count >= 3, let r = sub[2] as? String, !r.isEmpty { out += r }
            } else if let chunk = sub.first as? String {
                out += chunk
            }
        }
        return out.isEmpty ? nil : out
    }

    private static func parseClients5Text(_ body: String) -> String? {
        guard let data = body.data(using: .utf8),
              let arr = (try? JSONSerialization.jsonObject(with: data)) as? [Any],
              let first = arr.first else { return nil }
        if let inner = first as? [Any], let s = inner.first as? String, !s.isEmpty { return s }
        if let s = first as? String, !s.isEmpty { return s }
        return nil
    }

    private static func translateChunk(_ chunk: [String], targetLang: String) async -> [String]? {
        let joined = chunk.joined(separator: "\n")
        let encLang = formEncode(targetLang)
        let endpoints: [(String, Bool)] = [
            ("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=\(encLang)&dt=t", false),
            ("https://clients5.google.com/translate_a/t?client=dict-chrome-ex&sl=auto&tl=\(encLang)", true),
            ("https://translate.googleapis.com/translate_a/single?client=dict-chrome-ex&sl=auto&tl=\(encLang)&dt=t", false),
        ]
        for (url, isClients5) in endpoints {
            guard let body = await postForm(url, text: joined) else { continue }
            let raw = isClients5 ? parseClients5Text(body) : parseGoogleSingleText(body, romanize: false)
            guard let text = raw else { continue }
            let split = text.replacingOccurrences(of: "\r\n", with: "\n").components(separatedBy: "\n")
            if split.count == chunk.count { return split }
            if split.count == chunk.count + 1 && split.last?.isEmpty == true { return Array(split.dropLast()) }
        }
        return nil
    }

    private static func fetchRomanizedLines(_ lines: [String]) async -> [String] {
        var out: [String] = []
        for chunk in chunkLines(lines, maxChars: 700) {
            let joined = chunk.joined(separator: "\n")
            let body: String?
            if let first = await postForm("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=en&dt=rm", text: joined) {
                body = first
            } else {
                body = await postForm("https://translate.googleapis.com/translate_a/single?client=dict-chrome-ex&sl=auto&tl=en&dt=rm", text: joined)
            }
            if let body, let raw = parseGoogleSingleText(body, romanize: true) {
                let split = raw.replacingOccurrences(of: "\r\n", with: "\n").components(separatedBy: "\n")
                if split.count == chunk.count {
                    out.append(contentsOf: split.map { $0.trimmingCharacters(in: .whitespaces) })
                    continue
                }
            }
            // Fallback line-by-line if batch collapses newlines (common for CJK)
            for line in chunk {
                let t = line.trimmingCharacters(in: .whitespaces)
                if t.isEmpty { out.append(""); continue }
                if let b = await postForm("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=en&dt=rm", text: t),
                   let r = parseGoogleSingleText(b, romanize: true) {
                    out.append(r.replacingOccurrences(of: "\n", with: " ").trimmingCharacters(in: .whitespaces))
                } else {
                    out.append("")
                }
            }
        }
        return out
    }

    private static func parseGeminiJsonArray(_ responseData: Data) -> [String]? {
        guard let root = (try? JSONSerialization.jsonObject(with: responseData)) as? [String: Any],
              let candidates = root["candidates"] as? [[String: Any]],
              let first = candidates.first,
              let content = first["content"] as? [String: Any],
              let parts = content["parts"] as? [[String: Any]] else {
            return nil
        }
        var raw = parts.compactMap { $0["text"] as? String }.joined().trimmingCharacters(in: .whitespacesAndNewlines)
        if raw.hasPrefix("```") {
            if let nl = raw.firstIndex(of: "\n") {
                raw = String(raw[raw.index(after: nl)...])
            }
            if let endFence = raw.range(of: "```", options: .backwards) {
                raw = String(raw[..<endFence.lowerBound])
            }
            raw = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        if let s = raw.firstIndex(of: "["), let e = raw.lastIndex(of: "]"), s < e {
            raw = String(raw[s...e])
        }
        guard let arrData = raw.data(using: .utf8),
              let arr = (try? JSONSerialization.jsonObject(with: arrData)) as? [Any] else {
            return nil
        }
        return arr.map { item in
            if let str = item as? String { return str.trimmingCharacters(in: .whitespacesAndNewlines) }
            return ""
        }
    }

    private static func fetchTranslatedWithGemini(_ lines: [String], targetLang: String, apiKey: String) async -> [String]? {
        let langOpt = LanguageOption.byCode(targetLang)
        let langDesc = langOpt.code.caseInsensitiveCompare(targetLang) == .orderedSame
            ? "\(langOpt.label) (\(langOpt.nativeName), BCP-47 code: \(langOpt.code))"
            : targetLang

        var output = Array(repeating: "", count: lines.count)
        let batchSize = 40
        var anyBatchOk = false
        var preferredModel: String? = nil

        var start = 0
        while start < lines.count {
            let end = min(start + batchSize, lines.count)
            let batch = Array(lines[start..<end])
            let nonBlankIndices = batch.indices.filter { !batch[$0].trimmingCharacters(in: .whitespaces).isEmpty }
            if nonBlankIndices.isEmpty {
                start = end
                continue
            }
            let subset = nonBlankIndices.map { batch[$0] }
            guard let subsetData = try? JSONSerialization.data(withJSONObject: subset),
                  let subsetJson = String(data: subsetData, encoding: .utf8) else {
                start = end
                continue
            }

            let prompt = "Translate each song lyric line in the JSON array below into natural, poetic \(langDesc). " +
                "Return ONLY a JSON array of strings with EXACTLY \(nonBlankIndices.count) elements, preserving line order 1-to-1. " +
                "If a line is already naturally written in \(langDesc), return an empty string \"\" for that line. " +
                "Do not include explanations, romanization, numbering, or markdown.\n\(subsetJson)"

            let payload: [String: Any] = [
                "contents": [["parts": [["text": prompt]]]],
                "generationConfig": [
                    "temperature": 0.2,
                    "responseMimeType": "application/json",
                ],
            ]
            guard let bodyData = try? JSONSerialization.data(withJSONObject: payload) else {
                start = end
                continue
            }

            let models: [String]
            if let pref = preferredModel {
                models = [pref] + ApiKeyVerifier.geminiModels.filter { $0 != pref }
            } else {
                models = ApiKeyVerifier.geminiModels
            }

            var batchTranslated: [String]? = nil
            for model in models {
                guard let url = URL(string: "https://generativelanguage.googleapis.com/v1beta/models/\(model):generateContent") else {
                    continue
                }
                var req = URLRequest(url: url, timeoutInterval: 25)
                req.httpMethod = "POST"
                req.setValue(userAgent, forHTTPHeaderField: "User-Agent")
                req.setValue(apiKey, forHTTPHeaderField: "x-goog-api-key")
                req.setValue("application/json", forHTTPHeaderField: "Content-Type")
                req.httpBody = bodyData

                guard let (data, resp) = try? await URLSession.shared.data(for: req),
                      let http = resp as? HTTPURLResponse else {
                    continue
                }
                if http.statusCode == 401 || http.statusCode == 403 || http.statusCode == 429 {
                    return anyBatchOk ? output : nil
                }
                guard (200..<300).contains(http.statusCode),
                      let parsed = parseGeminiJsonArray(data),
                      parsed.count == nonBlankIndices.count else {
                    continue
                }
                preferredModel = model
                batchTranslated = parsed
                break
            }

            if let translated = batchTranslated {
                anyBatchOk = true
                for (subIdx, localIdx) in nonBlankIndices.enumerated() {
                    let orig = batch[localIdx].trimmingCharacters(in: .whitespaces)
                    let cand = translated[subIdx].trimmingCharacters(in: .whitespaces)
                    output[start + localIdx] = (cand.isEmpty || cand.caseInsensitiveCompare(orig) == .orderedSame) ? "" : cand
                }
            }
            start = end
        }
        return anyBatchOk ? output : nil
    }

    private static func fetchTranslatedLines(_ lines: [String], targetLang: String, geminiApiKey: String = "") async -> [String] {
        let key = geminiApiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        if !key.isEmpty {
            if let aiLines = await fetchTranslatedWithGemini(lines, targetLang: targetLang, apiKey: key),
               aiLines.count == lines.count {
                let missing = lines.indices.filter {
                    !lines[$0].trimmingCharacters(in: .whitespaces).isEmpty && aiLines[$0].isEmpty
                }
                if missing.isEmpty { return aiLines }
                var merged = aiLines
                let fallbackSubset = await fetchTranslatedLinesFree(missing.map { lines[$0] }, targetLang: targetLang)
                for (subIdx, origIdx) in missing.enumerated() where subIdx < fallbackSubset.count {
                    if !fallbackSubset[subIdx].isEmpty { merged[origIdx] = fallbackSubset[subIdx] }
                }
                return merged
            }
        }
        return await fetchTranslatedLinesFree(lines, targetLang: targetLang)
    }

    private static func fetchTranslatedLinesFree(_ lines: [String], targetLang: String) async -> [String] {
        var out: [String] = []
        for chunk in chunkLines(lines, maxChars: 750) {
            if let batch = await translateChunk(chunk, targetLang: targetLang), batch.count == chunk.count {
                out.append(contentsOf: batch.map { $0.trimmingCharacters(in: .whitespaces) })
            } else {
                for line in chunk {
                    let t = line.trimmingCharacters(in: .whitespaces)
                    if t.isEmpty { out.append(""); continue }
                    let one = await translateChunk([t], targetLang: targetLang)?.first?.trimmingCharacters(in: .whitespaces) ?? ""
                    out.append(one)
                }
            }
        }
        return out
    }

    private static func resolveTranslatedLines(
        copy: LyricsResult,
        texts: [String],
        keepEmbeddedTr: Bool,
        targetLang: String,
        geminiApiKey: String
    ) async -> [String] {
        if keepEmbeddedTr {
            let missing = copy.lines.indices.filter {
                (copy.lines[$0].translatedText ?? "").isEmpty &&
                !copy.lines[$0].text.trimmingCharacters(in: .whitespaces).isEmpty
            }
            if missing.isEmpty { return copy.lines.map { $0.translatedText ?? "" } }
            let filled = await fetchTranslatedLines(missing.map { copy.lines[$0].text }, targetLang: targetLang, geminiApiKey: geminiApiKey)
            var merged = copy.lines.map { $0.translatedText ?? "" }
            for (subIdx, origIdx) in missing.enumerated() where subIdx < filled.count {
                if !filled[subIdx].isEmpty { merged[origIdx] = filled[subIdx] }
            }
            return merged
        }
        return await fetchTranslatedLines(texts, targetLang: targetLang, geminiApiKey: geminiApiKey)
    }

    static func enrichTransforms(result: LyricsResult, romanize: Bool, translate: Bool, targetLang: String, geminiApiKey: String = "") async -> LyricsResult {
        var copy = result
        guard romanize || translate else { return copy }
        let texts = copy.lines.map { $0.text }
        guard !texts.isEmpty else { return copy }

        // Only translate lines that don't already have an embedded translation (when targeting English)
        let targetBase = targetLang.components(separatedBy: "-").first?.lowercased() ?? "en"
        let keepEmbeddedTr = targetBase == "en" && copy.lines.contains { !($0.translatedText ?? "").isEmpty }

        let romLines: [String]
        let trLines: [String]
        if romanize && translate {
            async let r = fetchRomanizedLines(texts)
            async let t = resolveTranslatedLines(copy: copy, texts: texts, keepEmbeddedTr: keepEmbeddedTr, targetLang: targetLang, geminiApiKey: geminiApiKey)
            (romLines, trLines) = await (r, t)
        } else if romanize {
            romLines = await fetchRomanizedLines(texts)
            trLines = []
        } else {
            romLines = []
            trLines = await resolveTranslatedLines(copy: copy, texts: texts, keepEmbeddedTr: keepEmbeddedTr, targetLang: targetLang, geminiApiKey: geminiApiKey)
        }

        if romanize {
            for i in 0..<min(copy.lines.count, romLines.count) {
                let cand = romLines[i].trimmingCharacters(in: .whitespaces)
                if !cand.isEmpty && cand.lowercased() != copy.lines[i].text.trimmingCharacters(in: .whitespaces).lowercased() {
                    copy.lines[i].romanizedText = cand
                }
            }
        }
        if translate {
            for i in 0..<min(copy.lines.count, trLines.count) {
                let cand = trLines[i].trimmingCharacters(in: .whitespaces)
                if !cand.isEmpty && cand.lowercased() != copy.lines[i].text.trimmingCharacters(in: .whitespaces).lowercased() {
                    copy.lines[i].translatedText = cand
                }
            }
        }
        return copy
    }
}

private final class TTMLParserDelegate: NSObject, XMLParserDelegate {
    var lines: [LyricLine] = []
    private var inP = false
    private var pBegin = 0
    private var pEnd = 0
    private var pBuffer = ""
    private var pWords: [LyricWord] = []
    private var inSpan = false
    private var sBegin = 0
    private var sEnd = 0
    private var sBuffer = ""
    private var lineIdx = 0

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?, qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]) {
        let local = elementName.components(separatedBy: ":").last?.lowercased() ?? elementName.lowercased()
        if local == "p" {
            inP = true
            pBegin = parseTimeMs(attributeDict["begin"])
            pEnd = parseTimeMs(attributeDict["end"])
            pBuffer = ""
            pWords = []
        } else if local == "span" && inP {
            let role = attributeDict["ttm:role"]?.lowercased() ?? ""
            if role == "x-translation" || role == "x-roman" { return }
            inSpan = true
            sBegin = parseTimeMs(attributeDict["begin"])
            sEnd = parseTimeMs(attributeDict["end"])
            sBuffer = ""
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) {
        if inSpan {
            sBuffer += string
        } else if inP {
            pBuffer += string
        }
    }

    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName qName: String?) {
        let local = elementName.components(separatedBy: ":").last?.lowercased() ?? elementName.lowercased()
        if local == "span" && inSpan {
            inSpan = false
            let cleaned = sBuffer
            if !cleaned.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && sEnd > 0 {
                pWords.append(LyricWord(text: cleaned, startMs: sBegin, endMs: max(sBegin + 60, sEnd)))
            }
            pBuffer += cleaned
        } else if local == "p" && inP {
            inP = false
            let text = pBuffer.replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression).trimmingCharacters(in: .whitespacesAndNewlines)
            if !text.isEmpty {
                let start = pBegin > 0 ? pBegin : (pWords.first?.startMs ?? 0)
                let end = pEnd > start ? pEnd : (pWords.last?.endMs ?? start + 3000)
                lines.append(LyricLine(id: "ttml_\(lineIdx)_\(start)", startMs: start, endMs: end, text: text, words: pWords))
                lineIdx += 1
            }
        }
    }

    private func parseTimeMs(_ raw: String?) -> Int {
        guard let s = raw?.trimmingCharacters(in: .whitespaces), !s.isEmpty else { return 0 }
        if s.hasSuffix("s") {
            return Int((Double(s.dropLast()) ?? 0) * 1000)
        }
        let parts = s.components(separatedBy: ":")
        if parts.count == 3 {
            let h = Double(parts[0]) ?? 0
            let m = Double(parts[1]) ?? 0
            let sec = Double(parts[2]) ?? 0
            return Int((h * 3600 + m * 60 + sec) * 1000)
        } else if parts.count == 2 {
            let m = Double(parts[0]) ?? 0
            let sec = Double(parts[1]) ?? 0
            return Int((m * 60 + sec) * 1000)
        }
        return Int((Double(s) ?? 0) * 1000)
    }
}
