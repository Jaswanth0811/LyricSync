import Foundation
import SwiftUI

enum TrackDetailMode: Equatable {
    case song
    case lyrics
}

@MainActor
final class AppViewModel: ObservableObject {
    @Published var selectedTab: AppTab = .home
    @Published var settings: AppSettings = StorageService.shared.loadSettings()
    @Published var history: [TrackItem] = StorageService.shared.loadHistory()
    @Published var charts: [TrackItem] = []
    @Published var searchResults: [TrackItem] = []
    @Published var searchQuery: String = ""
    @Published var isSearching: Bool = false

    // Recognition state
    @Published var isListening: Bool = false
    @Published var isResyncing: Bool = false
    @Published var listeningPhase: String = "Tap to LyricSync"
    @Published var amplitude: Float = 0
    @Published var statusError: String? = nil

    // Active track sheet
    @Published var activeTrack: TrackItem? = nil
    @Published var detailMode: TrackDetailMode = .song
    @Published var relatedTracks: [TrackItem] = []
    @Published var lyrics: LyricsResult? = nil
    @Published var rawLyrics: LyricsResult? = nil
    @Published var allLyricsVersions: [LyricsSourceId: LyricsResult] = [:]
    @Published var tryingSource: LyricsSourceId? = nil
    @Published var isLoadingLyrics: Bool = false
    @Published var songInfo: SongInfoData? = nil
    @Published var currentPositionMs: Int = 0
    @Published var isClockRunning: Bool = false
    @Published var isLiveSynced: Bool = false
    @Published var lyricsOffsetMs: Int = 0
    @Published var isFullScreenLyrics: Bool = false

    // Full song YouTube Music playback
    let youtubePlayer = YouTubeFullSongPlayer()

    // Preview playback (kept for Search/Library/Charts)
    @Published var isPreviewSyncActive: Bool = false
    @Published var isPreviewPlaying: Bool = false
    @Published var previewPositionMs: Int = 0
    @Published var previewDurationMs: Int = 30_000

    // Artist profile stack
    @Published var activeArtist: ArtistInfo? = nil
    @Published var isLoadingArtist: Bool = false

    private let recognizer = AudioRecognitionService()
    private var listenTask: Task<Void, Never>? = nil
    private var lyricsTask: Task<Void, Never>? = nil
    private var clockTask: Task<Void, Never>? = nil
    private var trackStartDate: Date = Date()
    private var trackBaseOffsetMs: Int = 0

    init() {
        Task { await loadCharts() }
    }

    var preferredColorScheme: ColorScheme? {
        switch settings.themeMode {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }

    var effectivePositionMs: Int {
        if detailMode == .song {
            return youtubePlayer.state.trackId == activeTrack?.id ? youtubePlayer.state.positionMs : 0
        }
        return currentPositionMs
    }

    var effectiveDurationMs: Int {
        if detailMode == .song {
            if youtubePlayer.state.trackId == activeTrack?.id && youtubePlayer.state.durationMs > 0 {
                return youtubePlayer.state.durationMs
            }
            return activeTrack?.durationMs ?? 0
        }
        if let d = activeTrack?.durationMs, d > 0 { return d }
        if let end = lyrics?.lines.last?.endMs, end > 0 { return end }
        return 0
    }

    func updateSettings(_ updated: AppSettings) {
        let prevRom = settings.showRomanization
        let prevTrans = settings.showTranslation
        let prevLang = settings.translationLanguageCode
        let prevGemini = settings.geminiApiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        let prevRegion = settings.chartCountryCode
        settings = updated
        StorageService.shared.saveSettings(updated)

        let nextGemini = updated.geminiApiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        if prevRom != updated.showRomanization ||
            prevTrans != updated.showTranslation ||
            prevLang != updated.translationLanguageCode ||
            (updated.showTranslation && prevGemini != nextGemini) {
            Task { await refreshTransforms() }
        }
        if prevRegion != updated.chartCountryCode {
            Task { await loadCharts() }
        }
    }

    func toggleListen() {
        if isListening { stopListening() } else { startListening(isResync: false) }
    }

    func stopListening() {
        listenTask?.cancel()
        listenTask = nil
        recognizer.cancel()
        isListening = false
        isResyncing = false
        amplitude = 0
        listeningPhase = "Tap to LyricSync"
    }

    func startResync() {
        guard activeTrack != nil, !isResyncing else { return }
        stopPreview()
        youtubePlayer.pause()
        isPreviewSyncActive = false
        lyricsOffsetMs = 0
        detailMode = .lyrics
        startListening(isResync: true)
    }

    func setDetailMode(_ mode: TrackDetailMode) {
        guard detailMode != mode else { return }
        detailMode = mode
        if mode == .lyrics {
            youtubePlayer.pause()
            stopPreview()
        } else {
            clockTask?.cancel()
            isClockRunning = false
            if let t = activeTrack {
                youtubePlayer.prepare(track: t, autoPlay: false)
            }
        }
    }

    func toggleYouTubeSong(_ track: TrackItem) {
        stopPreview()
        clockTask?.cancel()
        isClockRunning = false
        if detailMode != .song { detailMode = .song }
        youtubePlayer.toggle(track: track)
    }

    func retryYouTubeSong(_ track: TrackItem) {
        stopPreview()
        clockTask?.cancel()
        isClockRunning = false
        if detailMode != .song { detailMode = .song }
        youtubePlayer.retry(track: track)
    }

    func toggleSaveActiveTrack() {
        guard let track = activeTrack else { return }
        if history.contains(where: { $0.cacheKey == track.cacheKey }) {
            history.removeAll { $0.cacheKey == track.cacheKey }
        } else {
            history.insert(track, at: 0)
        }
        StorageService.shared.saveHistory(history)
    }

    func pauseLiveClock() {
        clockTask?.cancel()
        clockTask = nil
        isClockRunning = false
    }

    private func startListening(isResync: Bool) {
        stopListening()
        statusError = nil
        isListening = true
        isResyncing = isResync
        listeningPhase = isResync ? "Re-syncing live audio..." : "Listening for music"

        listenTask = Task {
            repeat {
                let outcome = await recognizer.listenAndRecognize(
                    engineType: settings.recognitionEngine,
                    auddApiToken: settings.auddApiToken,
                    maxSeconds: isResync ? 8 : 11,
                    isResync: isResync,
                    onAmplitude: { [weak self] lvl in self?.amplitude = lvl },
                    onPhase: { [weak self] phase in self?.listeningPhase = phase }
                )
                if Task.isCancelled { break }
                switch outcome {
                case .matched(let matched):
                    isListening = false
                    isResyncing = false
                    amplitude = 0
                    if isResync, var existing = activeTrack, existing.title.caseInsensitiveCompare(matched.title) == .orderedSame {
                        existing.recognizedOffsetSec = matched.recognizedOffsetSec
                        existing.recognizedAnchorDate = matched.recognizedAnchorDate
                        existing.isLiveCapture = true
                        activeTrack = existing
                        isLiveSynced = true
                        anchorClock(to: existing)
                    } else {
                        openTrack(matched, saveToHistory: true, fromRecognition: true)
                    }
                    return
                case .noMatch:
                    if !settings.longSyncEnabled || isResync {
                        isListening = false
                        isResyncing = false
                        amplitude = 0
                        listeningPhase = "No match found. Tap to retry."
                        return
                    }
                    listeningPhase = "Long Sync · listening again..."
                case .error(let msg):
                    isListening = false
                    isResyncing = false
                    amplitude = 0
                    statusError = msg
                    listeningPhase = "Tap to LyricSync"
                    return
                }
            } while !Task.isCancelled && settings.longSyncEnabled && !isResync
        }
    }

    func openTrack(_ track: TrackItem, saveToHistory: Bool = false, fromRecognition: Bool = false) {
        stopPreview()
        youtubePlayer.stop()
        isPreviewSyncActive = false
        activeTrack = track
        detailMode = (fromRecognition || track.isLiveCapture) ? .lyrics : .song
        isLiveSynced = track.isLiveCapture
        relatedTracks = []
        lyrics = nil
        rawLyrics = nil
        allLyricsVersions = [:]
        lyricsOffsetMs = 0
        isFullScreenLyrics = false
        songInfo = SongInfoData(isLoading: true, trackTitle: track.title, artistName: track.artist, album: track.album, releaseDate: track.releaseDate, durationMs: track.durationMs, isrc: track.isrc, genre: track.genre)

        if saveToHistory {
            history.removeAll { $0.cacheKey == track.cacheKey }
            history.insert(track, at: 0)
            StorageService.shared.saveHistory(history)
        }

        if track.isLiveCapture {
            anchorClock(to: track)
        } else {
            clockTask?.cancel()
            isClockRunning = false
            currentPositionMs = 0
        }
        fetchLyrics(for: track, forcedSource: nil)
        Task {
            let enriched = await SongInfoService.enrichFromItunes(track)
            if activeTrack?.id == track.id {
                var merged = track
                if merged.previewUrl.isEmpty { merged.previewUrl = enriched.previewUrl }
                if merged.artworkUrl.isEmpty { merged.artworkUrl = enriched.artworkUrl }
                if merged.durationMs == 0 { merged.durationMs = enriched.durationMs }
                activeTrack = merged
                if !merged.isLiveCapture {
                    youtubePlayer.prepare(track: merged, autoPlay: settings.autoPlayPreview)
                }
            }
            let info = await SongInfoService.fetchSongInfo(track: track)
            if activeTrack?.id == track.id {
                songInfo = info
                if let top = info.primaryArtist?.topTracks, !top.isEmpty {
                    relatedTracks = top.filter { $0.cacheKey != track.cacheKey }
                }
            }
        }
    }

    func closeTrack() {
        clockTask?.cancel()
        lyricsTask?.cancel()
        stopPreview()
        youtubePlayer.pause()
        isPreviewSyncActive = false
        isClockRunning = false
        activeTrack = nil
        isFullScreenLyrics = false
    }

    func fetchLyrics(for track: TrackItem, forcedSource: LyricsSourceId?) {
        lyricsTask?.cancel()
        isLoadingLyrics = true
        lyricsTask = Task {
            let res = await LyricsService.fetchBestLyrics(
                track: track,
                settings: settings,
                forcedSource: forcedSource,
                onProgress: { [weak self] src, found in
                    Task { @MainActor in
                        self?.tryingSource = src
                        self?.allLyricsVersions = found
                    }
                }
            )
            if Task.isCancelled { return }
            allLyricsVersions = res.all
            rawLyrics = res.best
            tryingSource = nil
            isLoadingLyrics = false
            await refreshTransforms()
        }
    }

    func selectLyricsSource(_ source: LyricsSourceId) {
        guard let track = activeTrack else { return }
        if let cached = allLyricsVersions[source] {
            rawLyrics = cached
            Task { await refreshTransforms() }
        } else {
            fetchLyrics(for: track, forcedSource: source)
        }
    }

    func refreshTransforms() async {
        guard let raw = rawLyrics else {
            lyrics = nil
            return
        }
        lyrics = await LyricsService.enrichTransforms(
            result: raw,
            romanize: settings.showRomanization,
            translate: settings.showTranslation,
            targetLang: settings.translationLanguageCode,
            geminiApiKey: settings.geminiApiKey
        )
    }

    private func anchorClock(to track: TrackItem) {
        clockTask?.cancel()
        if track.isLiveCapture, let anchor = track.recognizedAnchorDate {
            trackBaseOffsetMs = Int(track.recognizedOffsetSec * 1000)
            trackStartDate = anchor
        } else {
            trackBaseOffsetMs = 0
            trackStartDate = Date()
        }
        isClockRunning = true
        clockTask = Task {
            while !Task.isCancelled {
                if !isPreviewSyncActive {
                    let elapsedMs = Int(Date().timeIntervalSince(trackStartDate) * 1000)
                    currentPositionMs = max(0, trackBaseOffsetMs + elapsedMs + lyricsOffsetMs)
                }
                try? await Task.sleep(nanoseconds: 50_000_000)
            }
        }
    }

    func togglePlayOrClock() {
        if let track = activeTrack, !track.previewUrl.isEmpty {
            togglePreview(track)
        } else if isClockRunning {
            clockTask?.cancel()
            isClockRunning = false
        } else {
            trackBaseOffsetMs = currentPositionMs
            trackStartDate = Date()
            isClockRunning = true
            clockTask = Task {
                while !Task.isCancelled {
                    let elapsedMs = Int(Date().timeIntervalSince(trackStartDate) * 1000)
                    currentPositionMs = max(0, trackBaseOffsetMs + elapsedMs + lyricsOffsetMs)
                    try? await Task.sleep(nanoseconds: 50_000_000)
                }
            }
        }
    }

    func togglePreview(_ track: TrackItem) {
        guard !track.previewUrl.isEmpty else { return }
        clockTask?.cancel()
        isClockRunning = false
        isPreviewSyncActive = true
        lyricsOffsetMs = 0
        recognizer.playPreview(urlString: track.previewUrl) { [weak self] playing, posMs, durMs in
            Task { @MainActor in
                self?.isPreviewPlaying = playing
                self?.previewPositionMs = posMs
                self?.previewDurationMs = max(1000, durMs)
            }
        }
    }

    func seekActive(toMs ms: Int) {
        let clamped = max(0, ms)
        if detailMode == .song {
            youtubePlayer.seek(toMs: clamped)
        } else {
            currentPositionMs = clamped
            trackBaseOffsetMs = clamped
            trackStartDate = Date()
        }
    }

    func stopPreview() {
        recognizer.stopPreview()
        isPreviewPlaying = false
        previewPositionMs = 0
    }

    func openArtist(name: String, mbId: String = "") {
        isLoadingArtist = true
        activeArtist = ArtistInfo(name: name, mbArtistId: mbId)
        Task {
            let loaded = await SongInfoService.fetchArtistProfile(name: name, mbIdHint: mbId)
            activeArtist = loaded
            isLoadingArtist = false
        }
    }

    func loadCharts() async {
        charts = await SongInfoService.fetchCharts(countryCode: settings.chartCountryCode, limit: 25)
    }

    func performSearch() async {
        isSearching = true
        searchResults = await SongInfoService.searchTracks(query: searchQuery, limit: 20)
        isSearching = false
    }

    func clearHistory() {
        history = []
        StorageService.shared.clearHistory()
    }

    func clearLyricsCache() {
        StorageService.shared.clearLyricsCache()
    }
}
