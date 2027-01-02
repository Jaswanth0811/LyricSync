import Foundation

enum AppTab: String, CaseIterable, Identifiable {
    case home = "Sync"
    case library = "Library"
    case charts = "Charts"
    case settings = "Settings"
    var id: String { rawValue }
    var icon: String {
        switch self {
        case .home: return "waveform"
        case .library: return "books.vertical.fill"
        case .charts: return "chart.line.uptrend.xyaxis"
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
    var isIndian: Bool = false

    static let indianLanguages: [LanguageOption] = [
        .init(code: "hi", label: "Hindi", nativeName: "हिन्दी", isIndian: true),
        .init(code: "bn", label: "Bengali", nativeName: "বাংলা", isIndian: true),
        .init(code: "te", label: "Telugu", nativeName: "తెలుగు", isIndian: true),
        .init(code: "mr", label: "Marathi", nativeName: "मराठी", isIndian: true),
        .init(code: "ta", label: "Tamil", nativeName: "தமிழ்", isIndian: true),
        .init(code: "ur", label: "Urdu", nativeName: "اردو", isIndian: true),
        .init(code: "gu", label: "Gujarati", nativeName: "ગુજરાતી", isIndian: true),
        .init(code: "kn", label: "Kannada", nativeName: "ಕನ್ನಡ", isIndian: true),
        .init(code: "or", label: "Odia", nativeName: "ଓଡ଼ିଆ", isIndian: true),
        .init(code: "ml", label: "Malayalam", nativeName: "മലയാളം", isIndian: true),
        .init(code: "pa", label: "Punjabi", nativeName: "ਪੰਜਾਬੀ", isIndian: true),
        .init(code: "as", label: "Assamese", nativeName: "অসমীয়া", isIndian: true),
        .init(code: "mai", label: "Maithili", nativeName: "मैथिली", isIndian: true),
        .init(code: "sat", label: "Santali", nativeName: "ᱥᱟᱱᱛᱟᱲᱤ", isIndian: true),
        .init(code: "ks", label: "Kashmiri", nativeName: "कॉशुर / کٲشُر", isIndian: true),
        .init(code: "ne", label: "Nepali", nativeName: "नेपाली", isIndian: true),
        .init(code: "sd", label: "Sindhi", nativeName: "سنڌي / सिन्धी", isIndian: true),
        .init(code: "gom", label: "Konkani", nativeName: "कोंकणी", isIndian: true),
        .init(code: "doi", label: "Dogri", nativeName: "डोगरी", isIndian: true),
        .init(code: "mni-Mtei", label: "Manipuri (Meiteilon)", nativeName: "ꯃꯩꯇꯩꯂꯣꯟ", isIndian: true),
        .init(code: "brx", label: "Bodo", nativeName: "बड़ो", isIndian: true),
        .init(code: "sa", label: "Sanskrit", nativeName: "संस्कृतम्", isIndian: true),
        .init(code: "bho", label: "Bhojpuri", nativeName: "भोजपुरी", isIndian: true),
        .init(code: "lus", label: "Mizo", nativeName: "Mizo ṭawng", isIndian: true),
        .init(code: "kha", label: "Khasi", nativeName: "Ka Ktien Khasi", isIndian: true),
        .init(code: "tcy", label: "Tulu", nativeName: "ತುಳು", isIndian: true),
    ]

    static let worldLanguages: [LanguageOption] = [
        .init(code: "en", label: "English", nativeName: "English"),
        .init(code: "es", label: "Spanish", nativeName: "Español"),
        .init(code: "fr", label: "French", nativeName: "Français"),
        .init(code: "de", label: "German", nativeName: "Deutsch"),
        .init(code: "ja", label: "Japanese", nativeName: "日本語"),
        .init(code: "ko", label: "Korean", nativeName: "한국어"),
        .init(code: "zh-CN", label: "Chinese (Simplified)", nativeName: "简体中文"),
        .init(code: "zh-TW", label: "Chinese (Traditional)", nativeName: "繁體中文"),
        .init(code: "ar", label: "Arabic", nativeName: "العربية"),
        .init(code: "pt", label: "Portuguese", nativeName: "Português"),
        .init(code: "ru", label: "Russian", nativeName: "Русский"),
        .init(code: "it", label: "Italian", nativeName: "Italiano"),
        .init(code: "nl", label: "Dutch", nativeName: "Nederlands"),
        .init(code: "pl", label: "Polish", nativeName: "Polski"),
        .init(code: "uk", label: "Ukrainian", nativeName: "Українська"),
        .init(code: "tr", label: "Turkish", nativeName: "Türkçe"),
        .init(code: "id", label: "Indonesian", nativeName: "Bahasa Indonesia"),
        .init(code: "ms", label: "Malay", nativeName: "Bahasa Melayu"),
        .init(code: "th", label: "Thai", nativeName: "ไทย"),
        .init(code: "vi", label: "Vietnamese", nativeName: "Tiếng Việt"),
        .init(code: "tl", label: "Filipino (Tagalog)", nativeName: "Filipino"),
        .init(code: "fa", label: "Persian (Farsi)", nativeName: "فارسی"),
        .init(code: "he", label: "Hebrew", nativeName: "עברית"),
        .init(code: "el", label: "Greek", nativeName: "Ελληνικά"),
        .init(code: "sv", label: "Swedish", nativeName: "Svenska"),
        .init(code: "no", label: "Norwegian", nativeName: "Norsk"),
        .init(code: "da", label: "Danish", nativeName: "Dansk"),
        .init(code: "fi", label: "Finnish", nativeName: "Suomi"),
        .init(code: "cs", label: "Czech", nativeName: "Čeština"),
        .init(code: "sk", label: "Slovak", nativeName: "Slovenčina"),
        .init(code: "hu", label: "Hungarian", nativeName: "Magyar"),
        .init(code: "ro", label: "Romanian", nativeName: "Română"),
        .init(code: "bg", label: "Bulgarian", nativeName: "Български"),
        .init(code: "hr", label: "Croatian", nativeName: "Hrvatski"),
        .init(code: "sr", label: "Serbian", nativeName: "Српски"),
        .init(code: "sl", label: "Slovenian", nativeName: "Slovenščina"),
        .init(code: "bs", label: "Bosnian", nativeName: "Bosanski"),
        .init(code: "mk", label: "Macedonian", nativeName: "Македонски"),
        .init(code: "sq", label: "Albanian", nativeName: "Shqip"),
        .init(code: "lt", label: "Lithuanian", nativeName: "Lietuvių"),
        .init(code: "lv", label: "Latvian", nativeName: "Latviešu"),
        .init(code: "et", label: "Estonian", nativeName: "Eesti"),
        .init(code: "ca", label: "Catalan", nativeName: "Català"),
        .init(code: "eu", label: "Basque", nativeName: "Euskara"),
        .init(code: "gl", label: "Galician", nativeName: "Galego"),
        .init(code: "cy", label: "Welsh", nativeName: "Cymraeg"),
        .init(code: "ga", label: "Irish", nativeName: "Gaeilge"),
        .init(code: "gd", label: "Scottish Gaelic", nativeName: "Gàidhlig"),
        .init(code: "is", label: "Icelandic", nativeName: "Íslenska"),
        .init(code: "mt", label: "Maltese", nativeName: "Malti"),
        .init(code: "sw", label: "Swahili", nativeName: "Kiswahili"),
        .init(code: "af", label: "Afrikaans", nativeName: "Afrikaans"),
        .init(code: "am", label: "Amharic", nativeName: "አማርኛ"),
        .init(code: "si", label: "Sinhala", nativeName: "සිංහල"),
        .init(code: "my", label: "Burmese (Myanmar)", nativeName: "မြန်မာ"),
        .init(code: "km", label: "Khmer", nativeName: "ខ្មែរ"),
        .init(code: "lo", label: "Lao", nativeName: "ລາວ"),
        .init(code: "jw", label: "Javanese", nativeName: "Basa Jawa"),
        .init(code: "su", label: "Sundanese", nativeName: "Basa Sunda"),
        .init(code: "ceb", label: "Cebuano", nativeName: "Binisaya"),
        .init(code: "ps", label: "Pashto", nativeName: "پښتو"),
        .init(code: "ku", label: "Kurdish (Kurmanji)", nativeName: "Kurmancî"),
        .init(code: "ckb", label: "Kurdish (Sorani)", nativeName: "سۆرانی"),
        .init(code: "az", label: "Azerbaijani", nativeName: "Azərbaycan"),
        .init(code: "ka", label: "Georgian", nativeName: "ქართული"),
        .init(code: "hy", label: "Armenian", nativeName: "Հայերեն"),
        .init(code: "kk", label: "Kazakh", nativeName: "Қазақ"),
        .init(code: "uz", label: "Uzbek", nativeName: "Oʻzbek"),
        .init(code: "tg", label: "Tajik", nativeName: "Тоҷикӣ"),
        .init(code: "ky", label: "Kyrgyz", nativeName: "Кыргызча"),
        .init(code: "tk", label: "Turkmen", nativeName: "Türkmen"),
        .init(code: "mn", label: "Mongolian", nativeName: "Монгол"),
        .init(code: "bo", label: "Tibetan", nativeName: "བོད་སྐད་"),
        .init(code: "ug", label: "Uyghur", nativeName: "ئۇيغۇرچە"),
        .init(code: "ht", label: "Haitian Creole", nativeName: "Kreyòl ayisyen"),
        .init(code: "so", label: "Somali", nativeName: "Soomaali"),
        .init(code: "ha", label: "Hausa", nativeName: "Hausa"),
        .init(code: "yo", label: "Yoruba", nativeName: "Yorùbá"),
        .init(code: "ig", label: "Igbo", nativeName: "Igbo"),
        .init(code: "zu", label: "Zulu", nativeName: "isiZulu"),
        .init(code: "xh", label: "Xhosa", nativeName: "isiXhosa"),
        .init(code: "sn", label: "Shona", nativeName: "chiShona"),
        .init(code: "st", label: "Sesotho", nativeName: "Sesotho"),
        .init(code: "rw", label: "Kinyarwanda", nativeName: "Ikinyarwanda"),
        .init(code: "mg", label: "Malagasy", nativeName: "Malagasy"),
        .init(code: "ny", label: "Chichewa", nativeName: "Chichewa"),
        .init(code: "ti", label: "Tigrinya", nativeName: "ትግርኛ"),
        .init(code: "om", label: "Oromo", nativeName: "Afaan Oromoo"),
        .init(code: "ln", label: "Lingala", nativeName: "Lingála"),
        .init(code: "lg", label: "Luganda", nativeName: "Luganda"),
        .init(code: "ak", label: "Twi", nativeName: "Akan"),
        .init(code: "eo", label: "Esperanto", nativeName: "Esperanto"),
        .init(code: "la", label: "Latin", nativeName: "Latina"),
        .init(code: "mi", label: "Māori", nativeName: "Te Reo Māori"),
        .init(code: "sm", label: "Samoan", nativeName: "Gagana Sāmoa"),
        .init(code: "haw", label: "Hawaiian", nativeName: "ʻŌlelo Hawaiʻi"),
        .init(code: "hmn", label: "Hmong", nativeName: "Hmoob"),
        .init(code: "yi", label: "Yiddish", nativeName: "ייִדיש"),
        .init(code: "lb", label: "Luxembourgish", nativeName: "Lëtzebuergesch"),
        .init(code: "fy", label: "Frisian", nativeName: "Frysk"),
        .init(code: "co", label: "Corsican", nativeName: "Corsu"),
        .init(code: "be", label: "Belarusian", nativeName: "Беларуская"),
        .init(code: "tt", label: "Tatar", nativeName: "Татар"),
        .init(code: "ba", label: "Bashkir", nativeName: "Башҡорт"),
        .init(code: "gn", label: "Guarani", nativeName: "Avañe'ẽ"),
        .init(code: "qu", label: "Quechua", nativeName: "Runasimi"),
        .init(code: "ay", label: "Aymara", nativeName: "Aymar aru"),
        .init(code: "ilo", label: "Ilocano", nativeName: "Ilokano"),
        .init(code: "war", label: "Waray", nativeName: "Winaray"),
        .init(code: "pam", label: "Kapampangan", nativeName: "Kapampangan"),
        .init(code: "bcl", label: "Bikol", nativeName: "Bikol"),
    ]

    static let all: [LanguageOption] = [worldLanguages[0]] + indianLanguages + Array(worldLanguages.dropFirst())

    static func byCode(_ code: String) -> LanguageOption {
        all.first { $0.code.caseInsensitiveCompare(code) == .orderedSame } ?? worldLanguages[0]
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
    var geminiApiKey: String = ""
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

    init() {}

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        themeMode = try c.decodeIfPresent(AppThemeMode.self, forKey: .themeMode) ?? .system
        glassBlurLevel = try c.decodeIfPresent(Double.self, forKey: .glassBlurLevel) ?? 24.0
        recognitionEngine = try c.decodeIfPresent(RecognitionEngine.self, forKey: .recognitionEngine) ?? .shazamFree
        auddApiToken = try c.decodeIfPresent(String.self, forKey: .auddApiToken) ?? ""
        betterLyricsApiKey = try c.decodeIfPresent(String.self, forKey: .betterLyricsApiKey) ?? ""
        geminiApiKey = try c.decodeIfPresent(String.self, forKey: .geminiApiKey) ?? ""
        discogsToken = try c.decodeIfPresent(String.self, forKey: .discogsToken) ?? ""
        lastFmApiKey = try c.decodeIfPresent(String.self, forKey: .lastFmApiKey) ?? ""
        musixmatchApiKey = try c.decodeIfPresent(String.self, forKey: .musixmatchApiKey) ?? ""
        prioritizeSyllableLyrics = try c.decodeIfPresent(Bool.self, forKey: .prioritizeSyllableLyrics) ?? true
        showRomanization = try c.decodeIfPresent(Bool.self, forKey: .showRomanization) ?? false
        showTranslation = try c.decodeIfPresent(Bool.self, forKey: .showTranslation) ?? false
        translationLanguageCode = try c.decodeIfPresent(String.self, forKey: .translationLanguageCode) ?? "en"
        longSyncEnabled = try c.decodeIfPresent(Bool.self, forKey: .longSyncEnabled) ?? false
        autoPlayPreview = try c.decodeIfPresent(Bool.self, forKey: .autoPlayPreview) ?? false
        hapticFeedback = try c.decodeIfPresent(Bool.self, forKey: .hapticFeedback) ?? true
        chartCountryCode = try c.decodeIfPresent(String.self, forKey: .chartCountryCode) ?? "in"
        lyricsSources = try c.decodeIfPresent([LyricsSourceConfig].self, forKey: .lyricsSources) ?? LyricsSourceConfig.defaultOrder
    }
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
    case gemini = "Gemini"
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
