import Foundation
import SwiftUI
import WebKit
import AVFoundation

struct YouTubeSongMatch: Equatable {
    let videoId: String
    let title: String
    let channel: String
    let durationMs: Int
    let score: Int
    let isOfficialAudio: Bool
}

enum YouTubePlayStatus: Equatable {
    case idle
    case resolving
    case buffering
    case playing
    case paused
    case unavailable
}

struct YouTubePlaybackState: Equatable {
    var trackId: String? = nil
    var status: YouTubePlayStatus = .idle
    var positionMs: Int = 0
    var durationMs: Int = 0
    var videoId: String? = nil
    var matchedTitle: String? = nil
    var errorMessage: String? = nil

    var isPlaying: Bool { status == .playing }
    var isBuffering: Bool { status == .resolving || status == .buffering }
    var isUnavailable: Bool { status == .unavailable }
}

enum YouTubeSongResolver {
    private static let negativeKeywords = [
        "slowed", "reverb", "sped up", "nightcore", "8d audio", "karaoke",
        "instrumental", "reaction", "cover", "tutorial", "piano cover",
        "guitar cover", "fancam", "concert", "live at", "live on", "live performance",
        "unplugged", "acoustic", "mashup", "parody", "ringtone", "trailer",
        "teaser", "behind the scenes", "interview", "podcast", "full album", "1 hour",
        "lo-fi", "lofi", "remix", "dj mix", "bass boosted",
    ]

    private static let positiveAudioKeywords = [
        "official audio", "full audio", "audio)", "(audio", "[audio", "audio]",
        "topic", "official lyric", "lyric video", "lyrics",
    ]

    private static var cache: [String: [YouTubeSongMatch]] = [:]

    private static func cacheKey(for track: TrackItem) -> String {
        "\(track.title.lowercased())|\(primaryArtist(track.artist).lowercased())"
    }

    static func clearCache(for track: TrackItem) {
        cache.removeValue(forKey: cacheKey(for: track))
    }

    static func findSongCandidates(track: TrackItem, forceRefresh: Bool = false) async -> [YouTubeSongMatch] {
        let key = cacheKey(for: track)
        if forceRefresh {
            cache.removeValue(forKey: key)
        } else if let hit = cache[key] {
            return hit
        }

        let title = cleanQueryTitle(track.title)
        let artist = primaryArtist(track.artist)
        let query = "\(title) \(artist)".trimmingCharacters(in: .whitespaces)
        guard !query.isEmpty else { return [] }

        async let ytm = searchYouTubeMusic(query: query, track: track)
        async let yt = searchYouTube(query: "\(query) official audio", track: track)
        let (ytmMatches, ytMatches) = await (ytm, yt)

        var byId: [String: YouTubeSongMatch] = [:]
        for m in ytmMatches + ytMatches {
            if let existing = byId[m.videoId] {
                if m.score > existing.score { byId[m.videoId] = m }
            } else {
                byId[m.videoId] = m
            }
        }

        let ranked = byId.values
            .filter { $0.score >= 38 }
            .sorted {
                if $0.isOfficialAudio != $1.isOfficialAudio { return $0.isOfficialAudio && !$1.isOfficialAudio }
                return $0.score > $1.score
            }
        let top = Array(ranked.prefix(5))
        if !top.isEmpty { cache[key] = top }
        return top
    }

    private static func postJson(urlStr: String, payload: [String: Any], origin: String) async -> [String: Any]? {
        guard let url = URL(string: urlStr),
              let data = try? JSONSerialization.data(withJSONObject: payload) else { return nil }
        var req = URLRequest(url: url, timeoutInterval: 10)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(origin, forHTTPHeaderField: "Origin")
        req.setValue("\(origin)/", forHTTPHeaderField: "Referer")
        req.setValue("Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148 Safari/604.1", forHTTPHeaderField: "User-Agent")
        req.httpBody = data
        guard let (respData, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse, (200..<300).contains(http.statusCode),
              let json = (try? JSONSerialization.jsonObject(with: respData)) as? [String: Any] else {
            return nil
        }
        return json
    }

    private static func searchYouTubeMusic(query: String, track: TrackItem) async -> [YouTubeSongMatch] {
        let payload: [String: Any] = [
            "context": [
                "client": [
                    "clientName": "WEB_REMIX",
                    "clientVersion": "1.20250101.01.00",
                    "hl": "en",
                    "gl": "IN",
                ]
            ],
            "query": query,
        ]
        guard let root = await postJson(urlStr: "https://music.youtube.com/youtubei/v1/search", payload: payload, origin: "https://music.youtube.com") else {
            return []
        }
        var out: [YouTubeSongMatch] = []
        walkYtm(root, track: track, out: &out)
        return out
    }

    private static func walkYtm(_ node: Any, track: TrackItem, out: inout [YouTubeSongMatch]) {
        if let dict = node as? [String: Any] {
            if let item = dict["musicResponsiveListItemRenderer"] as? [String: Any],
               let parsed = parseYtmItem(item, track: track) {
                out.append(parsed)
            }
            if let card = dict["musicCardShelfRenderer"] as? [String: Any],
               let parsed = parseYtmCard(card, track: track) {
                out.append(parsed)
            }
            for v in dict.values { walkYtm(v, track: track, out: &out) }
        } else if let arr = node as? [Any] {
            for x in arr { walkYtm(x, track: track, out: &out) }
        }
    }

    private static func parseYtmItem(_ item: [String: Any], track: TrackItem) -> YouTubeSongMatch? {
        let rawData = (try? JSONSerialization.data(withJSONObject: item)) ?? Data()
        let rawStr = String(data: rawData, encoding: .utf8) ?? ""
        if rawStr.contains("MUSIC_VIDEO_TYPE_PODCAST") { return nil }
        let isAtv = rawStr.contains("MUSIC_VIDEO_TYPE_ATV")

        var vid = (item["playlistItemData"] as? [String: Any])?["videoId"] as? String ?? ""
        if vid.count != 11 {
            if let ov = item["overlay"] { vid = findFirstVideoId(ov) }
        }
        guard vid.count == 11 else { return nil }

        var cols: [String] = []
        if let flexCols = item["flexColumns"] as? [[String: Any]] {
            for c in flexCols {
                if let r = (c["musicResponsiveListItemFlexColumnRenderer"] as? [String: Any])?["text"] as? [String: Any] {
                    let s = extractRunsText(r)
                    if !s.isEmpty { cols.append(s) }
                }
            }
        }
        let title = cols.first ?? ""
        guard !title.isEmpty else { return nil }
        let subtitle = cols.count > 1 ? cols[1] : ""
        let durMs = parseDurationMs(subtitle)
        let score = scoreCandidate(track: track, candTitle: title, candChannel: subtitle, candDurMs: durMs, isAtv: isAtv, fromYtm: true)
        return YouTubeSongMatch(
            videoId: vid,
            title: title,
            channel: subtitle,
            durationMs: durMs,
            score: score,
            isOfficialAudio: isAtv || isOfficialAudioText(title, subtitle)
        )
    }

    private static func parseYtmCard(_ card: [String: Any], track: TrackItem) -> YouTubeSongMatch? {
        let vid = findFirstVideoId(card["onTap"] ?? card)
        guard vid.count == 11 else { return nil }
        let rawData = (try? JSONSerialization.data(withJSONObject: card)) ?? Data()
        let rawStr = String(data: rawData, encoding: .utf8) ?? ""
        let isAtv = rawStr.contains("MUSIC_VIDEO_TYPE_ATV")
        let title = extractRunsText(card["title"] as? [String: Any])
        guard !title.isEmpty else { return nil }
        let subtitle = extractRunsText(card["subtitle"] as? [String: Any])
        let durMs = parseDurationMs(subtitle)
        let score = scoreCandidate(track: track, candTitle: title, candChannel: subtitle, candDurMs: durMs, isAtv: isAtv, fromYtm: true)
        return YouTubeSongMatch(
            videoId: vid,
            title: title,
            channel: subtitle,
            durationMs: durMs,
            score: score,
            isOfficialAudio: isAtv || isOfficialAudioText(title, subtitle)
        )
    }

    private static func searchYouTube(query: String, track: TrackItem) async -> [YouTubeSongMatch] {
        let payload: [String: Any] = [
            "context": [
                "client": [
                    "clientName": "WEB",
                    "clientVersion": "2.20250101.00.00",
                    "hl": "en",
                    "gl": "IN",
                ]
            ],
            "query": query,
        ]
        guard let root = await postJson(urlStr: "https://www.youtube.com/youtubei/v1/search", payload: payload, origin: "https://www.youtube.com") else {
            return []
        }
        var out: [YouTubeSongMatch] = []
        walkYt(root, track: track, out: &out)
        return out
    }

    private static func walkYt(_ node: Any, track: TrackItem, out: inout [YouTubeSongMatch]) {
        if let dict = node as? [String: Any] {
            if let vr = dict["videoRenderer"] as? [String: Any],
               let vid = vr["videoId"] as? String, vid.count == 11 {
                let title = extractRunsText(vr["title"] as? [String: Any])
                let channel = extractRunsText((vr["ownerText"] as? [String: Any]) ?? (vr["longBylineText"] as? [String: Any]))
                let durText = (vr["lengthText"] as? [String: Any])?["simpleText"] as? String ?? ""
                let durMs = parseDurationMs(durText)
                if !title.isEmpty {
                    let isTopic = channel.localizedCaseInsensitiveContains("- Topic")
                    let score = scoreCandidate(track: track, candTitle: title, candChannel: channel, candDurMs: durMs, isAtv: isTopic, fromYtm: false)
                    out.append(YouTubeSongMatch(
                        videoId: vid,
                        title: title,
                        channel: channel,
                        durationMs: durMs,
                        score: score,
                        isOfficialAudio: isTopic || isOfficialAudioText(title, channel)
                    ))
                }
            }
            for v in dict.values { walkYt(v, track: track, out: &out) }
        } else if let arr = node as? [Any] {
            for x in arr { walkYt(x, track: track, out: &out) }
        }
    }

    private static func scoreCandidate(track: TrackItem, candTitle: String, candChannel: String, candDurMs: Int, isAtv: Bool, fromYtm: Bool) -> Int {
        let tNorm = cleanQueryTitle(track.title).lowercased()
        let aNorm = primaryArtist(track.artist).lowercased()
        let cTitle = candTitle.lowercased()
        let cChan = candChannel.lowercased()
        let combined = "\(cTitle) \(cChan)"

        var score = 0
        if fromYtm { score += 10 }
        if isAtv { score += 35 }

        let titleTokens = tokenize(tNorm)
        if !titleTokens.isEmpty {
            let hits = titleTokens.filter { cTitle.contains($0) }.count
            let ratio = Double(hits) / Double(titleTokens.count)
            score += Int(ratio * 55)
            if ratio < 0.5 { score -= 50 }
        }
        if !tNorm.isEmpty && cTitle.contains(tNorm) { score += 20 }

        let artistTokens = tokenize(aNorm)
        if !artistTokens.isEmpty {
            let hits = artistTokens.filter { combined.contains($0) }.count
            if hits > 0 {
                score += Int(Double(hits) / Double(artistTokens.count) * 30)
            } else {
                score -= 25
            }
        }

        if cChan.contains("- topic") { score += 28 }
        if cChan.contains("vevo") { score += 14 }
        if positiveAudioKeywords.contains(where: { combined.contains($0) }) { score += 22 }
        if cTitle.contains("official video") || cTitle.contains("official mv") { score += 8 }

        for bad in negativeKeywords {
            if cTitle.contains(bad) && !tNorm.contains(bad) { score -= 65 }
        }
        if combined.contains("episode") { score -= 60 }

        if candDurMs > 0 {
            if candDurMs < 45_000 || candDurMs > 12 * 60_000 {
                score -= 50
            } else if track.durationMs > 0 {
                let diffSec = abs(candDurMs - track.durationMs) / 1000
                if diffSec <= 4 { score += 22 }
                else if diffSec <= 12 { score += 14 }
                else if diffSec <= 25 { score += 6 }
                else if diffSec > 75 { score -= 30 }
            }
        }
        return score
    }

    private static func isOfficialAudioText(_ title: String, _ channel: String) -> Bool {
        let c = "\(title) \(channel)".lowercased()
        return c.contains("official audio") || c.contains("full audio") || c.contains("- topic")
    }

    private static func cleanQueryTitle(_ raw: String) -> String {
        raw.replacingOccurrences(of: "\\s*\\(feat\\.?[^)]*\\)", with: "", options: [.regularExpression, .caseInsensitive])
            .replacingOccurrences(of: "\\s*\\[feat\\.?[^\\]]*\\]", with: "", options: [.regularExpression, .caseInsensitive])
            .replacingOccurrences(of: "\\s*-\\s*Single$", with: "", options: [.regularExpression, .caseInsensitive])
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func primaryArtist(_ raw: String) -> String {
        raw.components(separatedBy: ",").first?
            .components(separatedBy: "&").first?
            .components(separatedBy: " feat.").first?
            .components(separatedBy: " ft.").first?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? raw
    }

    private static func tokenize(_ s: String) -> [String] {
        s.components(separatedBy: CharacterSet.alphanumerics.inverted).filter { $0.count >= 2 }
    }

    private static func extractRunsText(_ obj: [String: Any]?) -> String {
        guard let obj else { return "" }
        if let runs = obj["runs"] as? [[String: Any]] {
            return runs.compactMap { $0["text"] as? String }.joined().trimmingCharacters(in: .whitespacesAndNewlines)
        }
        return (obj["simpleText"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func findFirstVideoId(_ obj: Any) -> String {
        guard let data = try? JSONSerialization.data(withJSONObject: obj),
              let s = String(data: data, encoding: .utf8),
              let regex = try? NSRegularExpression(pattern: "\"videoId\"\\s*:\\s*\"([a-zA-Z0-9_-]{11})\"") else { return "" }
        let ns = s as NSString
        guard let m = regex.firstMatch(in: s, range: NSRange(location: 0, length: ns.length)) else { return "" }
        return ns.substring(with: m.range(at: 1))
    }

    private static func parseDurationMs(_ text: String) -> Int {
        guard let regex = try? NSRegularExpression(pattern: "(?:(\\d+):)?(\\d{1,2}):(\\d{2})") else { return 0 }
        let ns = text as NSString
        guard let m = regex.firstMatch(in: text, range: NSRange(location: 0, length: ns.length)) else { return 0 }
        let h = m.range(at: 1).location != NSNotFound ? (Int(ns.substring(with: m.range(at: 1))) ?? 0) : 0
        let min = Int(ns.substring(with: m.range(at: 2))) ?? 0
        let sec = Int(ns.substring(with: m.range(at: 3))) ?? 0
        return (h * 3600 + min * 60 + sec) * 1000
    }
}

@MainActor
final class YouTubeFullSongPlayer: NSObject, ObservableObject, WKScriptMessageHandler {
    @Published var state = YouTubePlaybackState()

    fileprivate var webView: WKWebView? = nil
    private var bridgeReady = false
    private var activeTrack: TrackItem? = nil
    private var candidates: [YouTubeSongMatch] = []
    private var candidateIndex = 0
    private var autoPlayWhenReady = false
    private var pendingCommand: String? = nil
    private var resolveTask: Task<Void, Never>? = nil
    private var tickerTask: Task<Void, Never>? = nil
    private var watchdogTask: Task<Void, Never>? = nil
    private var lastBridgePosMs = 0
    private var lastBridgeDate = Date()

    func attach(webView wv: WKWebView) {
        if self.webView === wv { return }
        self.webView = wv
        bridgeReady = false
        wv.loadHTMLString(Self.embedHtml, baseURL: URL(string: "https://www.youtube.com"))
    }

    func prepare(track: TrackItem, autoPlay: Bool = false) {
        if state.trackId == track.id && !candidates.isEmpty && !state.isUnavailable {
            if autoPlay && !state.isPlaying { resume() }
            return
        }
        stopCurrent(resetTrack: false)
        activeTrack = track
        candidates = []
        candidateIndex = 0
        autoPlayWhenReady = autoPlay
        state = YouTubePlaybackState(trackId: track.id, status: .resolving, durationMs: track.durationMs)

        resolveTask?.cancel()
        resolveTask = Task {
            let found = await YouTubeSongResolver.findSongCandidates(track: track)
            if Task.isCancelled || activeTrack?.id != track.id { return }
            guard !found.isEmpty else {
                markUnavailable("Song is not available on YouTube Music.")
                return
            }
            candidates = found
            candidateIndex = 0
            loadCurrentCandidate(autoPlay: autoPlayWhenReady)
        }
    }

    func retry(track: TrackItem) {
        YouTubeSongResolver.clearCache(for: track)
        stopCurrent(resetTrack: false)
        activeTrack = track
        candidates = []
        candidateIndex = 0
        autoPlayWhenReady = true
        state = YouTubePlaybackState(trackId: track.id, status: .resolving, durationMs: track.durationMs)

        resolveTask?.cancel()
        resolveTask = Task {
            let found = await YouTubeSongResolver.findSongCandidates(track: track, forceRefresh: true)
            if Task.isCancelled || activeTrack?.id != track.id { return }
            guard !found.isEmpty else {
                markUnavailable("Song is not available on YouTube Music.")
                return
            }
            candidates = found
            candidateIndex = 0
            loadCurrentCandidate(autoPlay: true)
        }
    }

    func toggle(track: TrackItem) {
        if state.trackId == track.id {
            switch state.status {
            case .playing: pause()
            case .paused: resume()
            case .unavailable: retry(track: track)
            case .resolving, .buffering:
                autoPlayWhenReady.toggle()
                if !autoPlayWhenReady { pause() }
            case .idle: prepare(track: track, autoPlay: true)
            }
        } else {
            prepare(track: track, autoPlay: true)
        }
    }

    func resume() {
        guard let track = activeTrack else { return }
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
        try? AVAudioSession.sharedInstance().setActive(true)
        autoPlayWhenReady = true
        guard !candidates.isEmpty else { prepare(track: track, autoPlay: true); return }
        if state.isUnavailable { prepare(track: track, autoPlay: true); return }
        if state.durationMs > 0 && state.positionMs >= state.durationMs - 500 { seek(toMs: 0) }
        eval("if(window.lsPlay) lsPlay();")
        state.status = .buffering
        startWatchdog(expectedIdx: candidateIndex)
    }

    func pause() {
        autoPlayWhenReady = false
        watchdogTask?.cancel()
        tickerTask?.cancel()
        eval("if(window.lsPause) lsPause();")
        if state.status == .playing || state.status == .buffering {
            state.status = .paused
        }
    }

    func seek(toMs ms: Int) {
        let clamped = state.durationMs > 0 ? max(0, min(state.durationMs, ms)) : max(0, ms)
        lastBridgePosMs = clamped
        lastBridgeDate = Date()
        state.positionMs = clamped
        eval("if(window.lsSeek) lsSeek(\(Double(clamped) / 1000.0));")
    }

    func stop() {
        stopCurrent(resetTrack: true)
    }

    private func stopCurrent(resetTrack: Bool) {
        resolveTask?.cancel(); resolveTask = nil
        tickerTask?.cancel(); tickerTask = nil
        watchdogTask?.cancel(); watchdogTask = nil
        autoPlayWhenReady = false
        eval("if(window.lsStop) lsStop();")
        if resetTrack {
            activeTrack = nil
            candidates = []
            candidateIndex = 0
            state = YouTubePlaybackState()
        }
    }

    private func loadCurrentCandidate(autoPlay: Bool) {
        guard let track = activeTrack, candidateIndex < candidates.count else {
            markUnavailable("Song is not available on YouTube Music.")
            return
        }
        let match = candidates[candidateIndex]
        lastBridgePosMs = 0
        lastBridgeDate = Date()
        state.trackId = track.id
        state.status = autoPlay ? .buffering : .paused
        state.videoId = match.videoId
        state.matchedTitle = match.title
        state.durationMs = match.durationMs > 0 ? match.durationMs : track.durationMs
        state.positionMs = 0
        state.errorMessage = nil

        let js = "if(window.lsLoad) lsLoad('\(match.videoId)', \(autoPlay ? "true" : "false"));"
        if bridgeReady && webView != nil {
            eval(js)
        } else {
            pendingCommand = js
        }
        if autoPlay { startWatchdog(expectedIdx: candidateIndex) }
    }

    private func tryNextOrFail(_ reason: String) {
        watchdogTask?.cancel()
        tickerTask?.cancel()
        if candidateIndex + 1 < candidates.count && activeTrack != nil {
            candidateIndex += 1
            loadCurrentCandidate(autoPlay: autoPlayWhenReady)
        } else {
            markUnavailable(reason)
        }
    }

    private func markUnavailable(_ msg: String) {
        watchdogTask?.cancel()
        tickerTask?.cancel()
        autoPlayWhenReady = false
        state.status = .unavailable
        state.errorMessage = msg
    }

    private func startWatchdog(expectedIdx: Int) {
        watchdogTask?.cancel()
        watchdogTask = Task {
            try? await Task.sleep(nanoseconds: 11_000_000_000)
            if !Task.isCancelled && candidateIndex == expectedIdx && state.status == .buffering && autoPlayWhenReady {
                tryNextOrFail("Song is not available on YouTube Music.")
            }
        }
    }

    private func startTicker() {
        tickerTask?.cancel()
        tickerTask = Task {
            while !Task.isCancelled && state.status == .playing {
                let deltaMs = Int(min(1.2, max(0.0, Date().timeIntervalSince(lastBridgeDate))) * 1000)
                let est = lastBridgePosMs + deltaMs
                state.positionMs = state.durationMs > 0 ? min(state.durationMs, est) : est
                try? await Task.sleep(nanoseconds: 45_000_000)
            }
        }
    }

    private func eval(_ js: String) {
        webView?.evaluateJavaScript(js, completionHandler: nil)
    }

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let body = message.body as? [String: Any],
              let event = body["event"] as? String else { return }
        switch event {
        case "ready":
            bridgeReady = true
            if let cmd = pendingCommand {
                eval(cmd)
                pendingCommand = nil
            }
        case "state":
            let code = body["code"] as? Int ?? -1
            let posMs = max(0, Int((body["pos"] as? Double ?? 0) * 1000))
            let durMs = max(0, Int((body["dur"] as? Double ?? 0) * 1000))
            lastBridgePosMs = posMs
            lastBridgeDate = Date()
            if durMs > 0 { state.durationMs = durMs }
            if code == 1 {
                watchdogTask?.cancel()
                state.status = .playing
                state.positionMs = posMs
                state.errorMessage = nil
                startTicker()
            } else if code == 2 {
                watchdogTask?.cancel()
                tickerTask?.cancel()
                state.status = .paused
                state.positionMs = posMs
            } else if code == 3 && autoPlayWhenReady {
                state.status = .buffering
                state.positionMs = posMs
            } else if code == 0 {
                watchdogTask?.cancel()
                tickerTask?.cancel()
                autoPlayWhenReady = false
                state.status = .paused
                state.positionMs = state.durationMs
            }
        case "time":
            let posMs = max(0, Int((body["pos"] as? Double ?? 0) * 1000))
            let durMs = max(0, Int((body["dur"] as? Double ?? 0) * 1000))
            lastBridgePosMs = posMs
            lastBridgeDate = Date()
            if durMs > 0 { state.durationMs = durMs }
            if state.status == .playing { state.positionMs = posMs }
        case "error":
            tryNextOrFail("Song is not available on YouTube Music.")
        default:
            break
        }
    }

    private static let embedHtml = """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width,initial-scale=1.0">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#p{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden;}</style>
</head>
<body>
<div id="p"></div>
<script>
var player=null,ready=false,pending=null,tick=null;
function post(o){try{window.webkit.messageHandlers.iosBridge.postMessage(o);}catch(e){}}
function startTick(){if(tick)return;tick=setInterval(function(){if(!player||!player.getCurrentTime)return;try{post({event:'time',pos:player.getCurrentTime()||0,dur:player.getDuration()||0});}catch(e){}},220);}
function stopTick(){if(tick){clearInterval(tick);tick=null;}}
function onYouTubeIframeAPIReady(){
  player=new YT.Player('p',{height:'100%',width:'100%',
    playerVars:{autoplay:0,controls:0,disablekb:1,fs:0,iv_load_policy:3,modestbranding:1,playsinline:1,rel:0,origin:'https://www.youtube.com',widget_referrer:'https://www.youtube.com'},
    events:{
      onReady:function(){ready=true;if(pending){var a=pending;pending=null;window.lsLoad(a.id,a.play);}post({event:'ready'});},
      onStateChange:function(e){var t=0,d=0;try{t=player.getCurrentTime()||0;d=player.getDuration()||0;}catch(err){}if(e.data===1)startTick();else stopTick();post({event:'state',code:e.data,pos:t,dur:d});},
      onError:function(e){stopTick();post({event:'error',code:e.data});}
    }
  });
}
window.lsLoad=function(id,p){if(!ready||!player){pending={id:id,play:p};return;}try{if(p)player.loadVideoById({videoId:id,startSeconds:0});else player.cueVideoById({videoId:id,startSeconds:0});}catch(e){post({event:'error',code:5});}};
window.lsPlay=function(){try{if(ready&&player)player.playVideo();}catch(e){}};
window.lsPause=function(){try{if(ready&&player)player.pauseVideo();}catch(e){}stopTick();};
window.lsStop=function(){try{if(ready&&player)player.stopVideo();}catch(e){}stopTick();};
window.lsSeek=function(s){try{if(ready&&player)player.seekTo(s,true);}catch(e){}};
var s=document.createElement('script');s.src='https://www.youtube.com/iframe_api';document.head.appendChild(s);
</script>
</body>
</html>
"""
}

struct YouTubeAudioHostView: UIViewRepresentable {
    let player: YouTubeFullSongPlayer

    func makeUIView(context: Context) -> WKWebView {
        let cfg = WKWebViewConfiguration()
        cfg.allowsInlineMediaPlayback = true
        cfg.mediaTypesRequiringUserActionForPlayback = []
        let cc = WKUserContentController()
        cc.add(player, name: "iosBridge")
        cfg.userContentController = cc
        let wv = WKWebView(frame: CGRect(x: 0, y: 0, width: 1, height: 1), configuration: cfg)
        wv.isOpaque = false
        wv.alpha = 0.01
        wv.backgroundColor = .clear
        player.attach(webView: wv)
        return wv
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}
}
