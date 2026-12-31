import Foundation

enum AppTab: String, CaseIterable, Identifiable {
    case home = "Sync"
    case library = "Library"
    case charts = "Charts"
    case artists = "Artists"
    case settings = "Settings"
    var id: String { rawValue }
    var icon: String {
        switch self {
        case .home: return "waveform"
        case .library: return "books.vertical.fill"
        case .charts: return "chart.line.uptrend.xyaxis"
        case .artists: return "person.2.fill"
        case .settings: return "gearshape.fill"
        }
    }
}

enum AppThemeMode: String, CaseIterable, Codable, Identifiable {
    case system = "system"
    case light = "light"
    case dark = "dark"
    var id: String { rawValue }
    var label: String {
        switch self {
        case .system: return "System"
        case .light: return "Light"
        case .dark: return "Dark"
        }
    }
    var icon: String {
        switch self {
        case .system: return "circle.lefthalf.filled"
        case .light: return "sun.max.fill"
        case .dark: return "moon.fill"
        }
    }
}

enum RecognitionEngine: String, CaseIterable, Codable, Identifiable {
    case shazamFree = "shazam_free"
    case auddApi = "audd_api"
    var id: String { rawValue }
    var label: String {
        switch self {
        case .shazamFree: return "Shazam Fingerprint (Free)"
        case .auddApi: return "AudD API"
        }
    }
    var description: String {
        switch self {
        case .shazamFree: return "On-device audio fingerprinting — free, no API key required."
        case .auddApi: return "Cloud recognition using your personal AudD token."
        }
    }
}

enum LyricsSourceId: String, CaseIterable, Codable, Identifiable {
    case betterLyricsPortato = "better_lyrics_portato"
    case lrcRed = "lrc_red"
    case biniLyrics = "bini_lyrics"
    case betterLyrics = "better_lyrics"
    case lyricsPlus = "lyrics_plus"
    case unison = "unison"
    case kugou = "kugou"
    case lrclib = "lrclib"
    case genius = "genius"

    var id: String { rawValue }
    var displayName: String {
        switch self {
        case .betterLyricsPortato: return "BetterLyrics Portato"
        case .lrcRed: return "lrc.red"
        case .biniLyrics: return "BiniLyrics"
        case .betterLyrics: return "BetterLyrics"
        case .lyricsPlus: return "LyricsPlus"
        case .unison: return "Unison"
        case .kugou: return "KuGou"
        case .lrclib: return "LRCLIB"
        case .genius: return "Genius"
        }
    }
    var subtitle: String {
        switch self {
        case .betterLyricsPortato: return "QQ syllable timings (cached tracks free)"
        case .lrcRed: return "Apple TTML syllable timings by ISRC"
        case .biniLyrics: return "Recording-matched Apple timings"
        case .betterLyrics: return "Community syllable TTML lyrics"
        case .lyricsPlus: return "Syllable-by-syllable community mirrors"
        case .unison: return "Curated syllable & synced lyrics"
        case .kugou: return "Time-synced Asian & global catalog"
        case .lrclib: return "Open line-synced LRC database"
        case .genius: return "Plain lyrics fallback"
        }
    }
}

struct LyricsSourceConfig: Codable, Identifiable, Equatable {
    var id: String { source.rawValue }
    let source: LyricsSourceId
    var enabled: Bool

    static let defaultOrder: [LyricsSourceConfig] = LyricsSourceId.allCases.map {
        LyricsSourceConfig(source: $0, enabled: true)
    }
}

enum LyricTimingType: String, Codable {
    case syllable
    case line
    case plain
    var badgeLabel: String {
        switch self {
        case .syllable: return "SYLLABLE"
        case .line: return "SYNCED"
        case .plain: return "PLAIN"
        }
    }
}

struct LyricWord: Codable, Hashable {
    let text: String
    let startMs: Int
    let endMs: Int
}

struct LyricLine: Codable, Hashable, Identifiable {
    let id: String
    let startMs: Int
    let endMs: Int
    let text: String
    var words: [LyricWord] = []
    var romanizedText: String? = nil
    var romanizedWords: [LyricWord] = []
    var translatedText: String? = nil

    var hasSyllables: Bool { !words.isEmpty }
    var isBreakDot: Bool { text.trimmingCharacters(in: .whitespaces).isEmpty }
}

struct LyricsResult: Codable, Equatable {
    let source: LyricsSourceId
    let attributionLabel: String
    let attributionUrl: String
    let timingType: LyricTimingType
    var lines: [LyricLine]
    var languageCode: String = ""
}

struct TrackItem: Codable, Identifiable, Hashable {
    let id: String
    var title: String
    var artist: String
    var album: String = ""
    var artworkUrl: String = ""
    var previewUrl: String = ""
    var genre: String = ""
    var releaseDate: String = ""
    var isrc: String = ""
    var durationMs: Int = 0
    var appleMusicUrl: String = ""
    var shazamUrl: String = ""
    var recognizedAtMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    var recognizedOffsetSec: Double = 0
    var recognizedAnchorDate: Date? = nil
    var isLiveCapture: Bool = false

    var cacheKey: String {
        "\(title.lowercased())|\(artist.lowercased())"
    }
}

struct LanguageOption: Identifiable, Hashable {
    var id: String { code }
    let code: String
    let label: String
    let nativeName: String

    static let all: [LanguageOption] = [
        .init(code: "en", label: "English", nativeName: "English"),
        .init(code: "hi", label: "Hindi", nativeName: "हिन्दी"),
        .init(code: "te", label: "Telugu", nativeName: "తెలుగు"),
        .init(code: "ta", label: "Tamil", nativeName: "தமிழ்"),
        .init(code: "ml", label: "Malayalam", nativeName: "മലയാളം"),
        .init(code: "kn", label: "Kannada", nativeName: "ಕನ್ನಡ"),
        .init(code: "ko", label: "Korean", nativeName: "한국어"),
        .init(code: "ja", label: "Japanese", nativeName: "日本語"),
        .init(code: "zh-CN", label: "Chinese", nativeName: "中文"),
        .init(code: "es", label: "Spanish", nativeName: "Español"),
        .init(code: "fr", label: "French", nativeName: "Français"),
        .init(code: "de", label: "German", nativeName: "Deutsch"),
        .init(code: "pt", label: "Portuguese", nativeName: "Português"),
        .init(code: "ar", label: "Arabic", nativeName: "العربية"),
        .init(code: "ru", label: "Russian", nativeName: "Русский"),
    ]

    static func byCode(_ code: String) -> LanguageOption {
        all.first { $0.code.caseInsensitiveCompare(code) == .orderedSame } ?? all[0]
    }
}

struct ChartRegion: Identifiable, Hashable {
    var id: String { code }
    let code: String
    let label: String
    let flag: String

    static let all: [ChartRegion] = [
        .init(code: "in", label: "India", flag: "🇮🇳"),
        .init(code: "us", label: "United States", flag: "🇺🇸"),
        .init(code: "gb", label: "United Kingdom", flag: "🇬🇧"),
        .init(code: "kr", label: "South Korea", flag: "🇰🇷"),
        .init(code: "jp", label: "Japan", flag: "🇯🇵"),
        .init(code: "de", label: "Germany", flag: "🇩🇪"),
        .init(code: "fr", label: "France", flag: "🇫🇷"),
        .init(code: "br", label: "Brazil", flag: "🇧🇷"),
        .init(code: "au", label: "Australia", flag: "🇦🇺"),
    ]
}

struct AppSettings: Codable, Equatable {
    var themeMode: AppThemeMode = .system
    var glassBlurLevel: Double = 24.0
    var recognitionEngine: RecognitionEngine = .shazamFree
    var auddApiToken: String = ""
    var betterLyricsApiKey: String = ""
    var discogsToken: String = ""
    var lastFmApiKey: String = ""
    var musixmatchApiKey: String = ""
    var prioritizeSyllableLyrics: Bool = true
    var showRomanization: Bool = false
    var showTranslation: Bool = false
    var translationLanguageCode: String = "en"
    var longSyncEnabled: Bool = false
    var autoPlayPreview: Bool = false
    var hapticFeedback: Bool = true
    var chartCountryCode: String = "in"
    var lyricsSources: [LyricsSourceConfig] = LyricsSourceConfig.defaultOrder
}

struct ArtistLink: Identifiable, Hashable {
    let id: String
    let platform: String
    let icon: String
    let url: String
}

struct ArtistMember: Identifiable, Hashable {
    let id: String
    let name: String
    let role: String
    var mbArtistId: String = ""
    var photoUrl: String = ""
}

struct ArtistInfo: Identifiable, Hashable {
    var id: String { mbArtistId.isEmpty ? name : mbArtistId }
    var name: String
    var mbArtistId: String = ""
    var bio: String = ""
    var photoUrl: String = ""
    var genre: String = ""
    var origin: String = ""
    var formed: String = ""
    var isGroup: Bool = false
    var fanCount: Int = 0
    var topTracks: [TrackItem] = []
    var members: [ArtistMember] = []
    var links: [ArtistLink] = []
}

struct SongInfoData: Equatable {
    var isLoading: Bool = false
    var trackTitle: String = ""
    var artistName: String = ""
    var album: String = ""
    var releaseDate: String = ""
    var durationMs: Int = 0
    var isrc: String = ""
    var genre: String = ""
    var label: String = ""
    var primaryArtist: ArtistInfo? = nil
}

enum ApiKeyKind: String, CaseIterable {
    case betterLyrics = "BetterLyrics"
    case audd = "AudD"
    case discogs = "Discogs"
    case lastFm = "Last.fm"
    case musixmatch = "Musixmatch"
}

enum ApiKeyVerifyState: Equatable {
    case idle
    case checking
    case valid(String)
    case invalid(String)
    case warning(String)
}
