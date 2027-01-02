package com.shazam.clone.model

enum class LyricsSourceId(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val supportsSyllable: Boolean,
) {
    BETTER_LYRICS_PORTATO(
        id = "betterlyrics_portato",
        displayName = "BetterLyrics Portato",
        subtitle = "QQ Music karaoke timings through BetterLyrics",
        supportsSyllable = true,
    ),
    LRC_RED(
        id = "lrc_red",
        displayName = "lrc.red",
        subtitle = "Apple timings by recording, syllable by syllable",
        supportsSyllable = true,
    ),
    BINI_LYRICS(
        id = "binilyrics",
        displayName = "BiniLyrics",
        subtitle = "The same Apple timings, matched on the recording itself",
        supportsSyllable = true,
    ),
    BETTER_LYRICS(
        id = "betterlyrics",
        displayName = "BetterLyrics",
        subtitle = "Apple Music timings, word by word",
        supportsSyllable = true,
    ),
    LYRICS_PLUS(
        id = "lyricsplus",
        displayName = "LyricsPlus",
        subtitle = "Syllable by syllable, on community mirrors",
        supportsSyllable = true,
    ),
    UNISON(
        id = "unison",
        displayName = "Unison",
        subtitle = "Contributed by listeners, so it has what nobody licensed",
        supportsSyllable = true,
    ),
    YOUTUBE_CAPTIONS(
        id = "youtube_captions",
        displayName = "YouTube captions",
        subtitle = "Timed captions matched to the exact playing video",
        supportsSyllable = false,
    ),
    YOUTUBE_MUSIC(
        id = "youtube_music",
        displayName = "YouTube Music",
        subtitle = "Timed lyrics from the playing video's Lyrics tab",
        supportsSyllable = false,
    ),
    KUGOU(
        id = "kugou",
        displayName = "KuGou",
        subtitle = "Whole lines, strong outside the English catalogue",
        supportsSyllable = false,
    ),
    LRCLIB(
        id = "lrclib",
        displayName = "LRCLIB",
        subtitle = "Whole lines only, and always up",
        supportsSyllable = false,
    ),
    GENIUS(
        id = "genius",
        displayName = "Genius",
        subtitle = "Plain text fallback, massive web catalogue",
        supportsSyllable = false,
    );

    companion object {
        fun fromId(id: String): LyricsSourceId? = entries.firstOrNull { it.id == id }
        val defaultOrder: List<LyricsSourceId> = entries.toList()
    }
}

data class LyricsSourceConfig(
    val source: LyricsSourceId,
    val enabled: Boolean = true,
) {
    companion object {
        fun defaults(): List<LyricsSourceConfig> =
            LyricsSourceId.defaultOrder.map { LyricsSourceConfig(it, enabled = true) }
    }
}

enum class LyricTimingType {
    SYLLABLE,
    WORD,
    LINE,
    PLAIN;

    val isWordLevel: Boolean get() = this == SYLLABLE || this == WORD
    val isSynced: Boolean get() = this != PLAIN
    val rank: Int
        get() = when (this) {
            SYLLABLE -> 3
            WORD -> 2
            LINE -> 1
            PLAIN -> 0
        }
}

data class LyricWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

data class LyricLine(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val words: List<LyricWord> = emptyList(),
    val isBackground: Boolean = false,
    val agent: String? = null,
    val romanized: String? = null,
    val romanizedWords: List<LyricWord> = emptyList(),
    val translated: String? = null,
)

data class LyricsAttribution(
    val label: String,
    val url: String? = null,
    val submitterName: String? = null,
    val submitterUrl: String? = null,
)

data class LyricsResult(
    val source: LyricsSourceId,
    val timingType: LyricTimingType,
    val lines: List<LyricLine>,
    val plainText: String,
    val attribution: LyricsAttribution? = null,
    val isrc: String? = null,
    val fetchedAtMs: Long = System.currentTimeMillis(),
)

data class TrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String = "",
    val previewUrl: String = "",
    val durationMs: Long = 0L,
    val genre: String = "",
    val releaseDate: String = "",
    val isrc: String = "",
    val shazamUrl: String = "",
    val appleMusicUrl: String = "",
    val recognizedAtMs: Long = System.currentTimeMillis(),
    val recognizedOffsetSec: Double = 0.0,
    val recognizedAnchorElapsedMs: Long = 0L,
) {
    val highResArtworkUrl: String
        get() = artworkUrl
            .replace("100x100bb", "800x800bb")
            .replace("300x300bb", "800x800bb")
            .replace("400x400bb", "800x800bb")
            .replace("60x60bb", "800x800bb")
            .replace("100x100", "800x800")

    val cacheKey: String
        get() = "${title.lowercase().trim()}|${artist.lowercase().trim()}"

    val hasLiveSyncAnchor: Boolean
        get() = recognizedOffsetSec > 0.0 && recognizedAnchorElapsedMs > 0L
}

enum class RecognitionEngine(val id: String, val label: String, val description: String) {
    SHAZAM_FREE(
        id = "shazam_free",
        label = "Songprint Fingerprint (Free)",
        description = "On-device audio signature matched against Shazam's catalog. No API key needed.",
    ),
    AUDD_API(
        id = "audd",
        label = "AudD Cloud API",
        description = "Sends an audio clip to AudD using your personal API token from dashboard.audd.io.",
    );

    companion object {
        fun fromId(id: String): RecognitionEngine =
            entries.firstOrNull { it.id == id } ?: SHAZAM_FREE
    }
}

enum class ListeningState {
    IDLE,
    LISTENING,
    SEARCHING,
    EXPANDING,
    MATCHED,
    NO_MATCH,
    ERROR,
}

data class LanguageOption(
    val code: String,
    val label: String,
    val nativeName: String,
    val isIndian: Boolean = false,
) {
    companion object {
        val indianLanguages = listOf(
            LanguageOption("hi", "Hindi", "हिन्दी", isIndian = true),
            LanguageOption("bn", "Bengali", "বাংলা", isIndian = true),
            LanguageOption("te", "Telugu", "తెలుగు", isIndian = true),
            LanguageOption("mr", "Marathi", "मराठी", isIndian = true),
            LanguageOption("ta", "Tamil", "தமிழ்", isIndian = true),
            LanguageOption("ur", "Urdu", "اردو", isIndian = true),
            LanguageOption("gu", "Gujarati", "ગુજરાતી", isIndian = true),
            LanguageOption("kn", "Kannada", "ಕನ್ನಡ", isIndian = true),
            LanguageOption("or", "Odia", "ଓଡ଼ିଆ", isIndian = true),
            LanguageOption("ml", "Malayalam", "മലയാളം", isIndian = true),
            LanguageOption("pa", "Punjabi", "ਪੰਜਾਬੀ", isIndian = true),
            LanguageOption("as", "Assamese", "অসমীয়া", isIndian = true),
            LanguageOption("mai", "Maithili", "मैथिली", isIndian = true),
            LanguageOption("sat", "Santali", "ᱥᱟᱱᱛᱟᱲᱤ", isIndian = true),
            LanguageOption("ks", "Kashmiri", "कॉशुर / کٲشُر", isIndian = true),
            LanguageOption("ne", "Nepali", "नेपाली", isIndian = true),
            LanguageOption("sd", "Sindhi", "سنڌي / सिन्धी", isIndian = true),
            LanguageOption("gom", "Konkani", "कोंकणी", isIndian = true),
            LanguageOption("doi", "Dogri", "डोगरी", isIndian = true),
            LanguageOption("mni-Mtei", "Manipuri (Meiteilon)", "ꯃꯩꯇꯩꯂꯣꯟ", isIndian = true),
            LanguageOption("brx", "Bodo", "बड़ो", isIndian = true),
            LanguageOption("sa", "Sanskrit", "संस्कृतम्", isIndian = true),
            LanguageOption("bho", "Bhojpuri", "भोजपुरी", isIndian = true),
            LanguageOption("lus", "Mizo", "Mizo ṭawng", isIndian = true),
            LanguageOption("kha", "Khasi", "Ka Ktien Khasi", isIndian = true),
            LanguageOption("tcy", "Tulu", "ತುಳು", isIndian = true),
        )

        val worldLanguages = listOf(
            LanguageOption("en", "English", "English"),
            LanguageOption("es", "Spanish", "Español"),
            LanguageOption("fr", "French", "Français"),
            LanguageOption("de", "German", "Deutsch"),
            LanguageOption("ja", "Japanese", "日本語"),
            LanguageOption("ko", "Korean", "한국어"),
            LanguageOption("zh-CN", "Chinese (Simplified)", "简体中文"),
            LanguageOption("zh-TW", "Chinese (Traditional)", "繁體中文"),
            LanguageOption("ar", "Arabic", "العربية"),
            LanguageOption("pt", "Portuguese", "Português"),
            LanguageOption("ru", "Russian", "Русский"),
            LanguageOption("it", "Italian", "Italiano"),
            LanguageOption("nl", "Dutch", "Nederlands"),
            LanguageOption("pl", "Polish", "Polski"),
            LanguageOption("uk", "Ukrainian", "Українська"),
            LanguageOption("tr", "Turkish", "Türkçe"),
            LanguageOption("id", "Indonesian", "Bahasa Indonesia"),
            LanguageOption("ms", "Malay", "Bahasa Melayu"),
            LanguageOption("th", "Thai", "ไทย"),
            LanguageOption("vi", "Vietnamese", "Tiếng Việt"),
            LanguageOption("tl", "Filipino (Tagalog)", "Filipino"),
            LanguageOption("fa", "Persian (Farsi)", "فارسی"),
            LanguageOption("he", "Hebrew", "עברית"),
            LanguageOption("el", "Greek", "Ελληνικά"),
            LanguageOption("sv", "Swedish", "Svenska"),
            LanguageOption("no", "Norwegian", "Norsk"),
            LanguageOption("da", "Danish", "Dansk"),
            LanguageOption("fi", "Finnish", "Suomi"),
            LanguageOption("cs", "Czech", "Čeština"),
            LanguageOption("sk", "Slovak", "Slovenčina"),
            LanguageOption("hu", "Hungarian", "Magyar"),
            LanguageOption("ro", "Romanian", "Română"),
            LanguageOption("bg", "Bulgarian", "Български"),
            LanguageOption("hr", "Croatian", "Hrvatski"),
            LanguageOption("sr", "Serbian", "Српски"),
            LanguageOption("sl", "Slovenian", "Slovenščina"),
            LanguageOption("bs", "Bosnian", "Bosanski"),
            LanguageOption("mk", "Macedonian", "Македонски"),
            LanguageOption("sq", "Albanian", "Shqip"),
            LanguageOption("lt", "Lithuanian", "Lietuvių"),
            LanguageOption("lv", "Latvian", "Latviešu"),
            LanguageOption("et", "Estonian", "Eesti"),
            LanguageOption("ca", "Catalan", "Català"),
            LanguageOption("eu", "Basque", "Euskara"),
            LanguageOption("gl", "Galician", "Galego"),
            LanguageOption("cy", "Welsh", "Cymraeg"),
            LanguageOption("ga", "Irish", "Gaeilge"),
            LanguageOption("gd", "Scottish Gaelic", "Gàidhlig"),
            LanguageOption("is", "Icelandic", "Íslenska"),
            LanguageOption("mt", "Maltese", "Malti"),
            LanguageOption("sw", "Swahili", "Kiswahili"),
            LanguageOption("af", "Afrikaans", "Afrikaans"),
            LanguageOption("am", "Amharic", "አማርኛ"),
            LanguageOption("si", "Sinhala", "සිංහල"),
            LanguageOption("my", "Burmese (Myanmar)", "မြန်မာ"),
            LanguageOption("km", "Khmer", "ខ្មែរ"),
            LanguageOption("lo", "Lao", "ລາວ"),
            LanguageOption("jw", "Javanese", "Basa Jawa"),
            LanguageOption("su", "Sundanese", "Basa Sunda"),
            LanguageOption("ceb", "Cebuano", "Binisaya"),
            LanguageOption("ps", "Pashto", "پښتو"),
            LanguageOption("ku", "Kurdish (Kurmanji)", "Kurmancî"),
            LanguageOption("ckb", "Kurdish (Sorani)", "سۆرانی"),
            LanguageOption("az", "Azerbaijani", "Azərbaycan"),
            LanguageOption("ka", "Georgian", "ქართული"),
            LanguageOption("hy", "Armenian", "Հայերեն"),
            LanguageOption("kk", "Kazakh", "Қазақ"),
            LanguageOption("uz", "Uzbek", "Oʻzbek"),
            LanguageOption("tg", "Tajik", "Тоҷикӣ"),
            LanguageOption("ky", "Kyrgyz", "Кыргызча"),
            LanguageOption("tk", "Turkmen", "Türkmen"),
            LanguageOption("mn", "Mongolian", "Монгол"),
            LanguageOption("bo", "Tibetan", "བོད་སྐད་"),
            LanguageOption("ug", "Uyghur", "ئۇيغۇرچە"),
            LanguageOption("ht", "Haitian Creole", "Kreyòl ayisyen"),
            LanguageOption("so", "Somali", "Soomaali"),
            LanguageOption("ha", "Hausa", "Hausa"),
            LanguageOption("yo", "Yoruba", "Yorùbá"),
            LanguageOption("ig", "Igbo", "Igbo"),
            LanguageOption("zu", "Zulu", "isiZulu"),
            LanguageOption("xh", "Xhosa", "isiXhosa"),
            LanguageOption("sn", "Shona", "chiShona"),
            LanguageOption("st", "Sesotho", "Sesotho"),
            LanguageOption("rw", "Kinyarwanda", "Ikinyarwanda"),
            LanguageOption("mg", "Malagasy", "Malagasy"),
            LanguageOption("ny", "Chichewa", "Chichewa"),
            LanguageOption("ti", "Tigrinya", "ትግርኛ"),
            LanguageOption("om", "Oromo", "Afaan Oromoo"),
            LanguageOption("ln", "Lingala", "Lingála"),
            LanguageOption("lg", "Luganda", "Luganda"),
            LanguageOption("ak", "Twi", "Akan"),
            LanguageOption("eo", "Esperanto", "Esperanto"),
            LanguageOption("la", "Latin", "Latina"),
            LanguageOption("mi", "Māori", "Te Reo Māori"),
            LanguageOption("sm", "Samoan", "Gagana Sāmoa"),
            LanguageOption("haw", "Hawaiian", "ʻŌlelo Hawaiʻi"),
            LanguageOption("hmn", "Hmong", "Hmoob"),
            LanguageOption("yi", "Yiddish", "ייִדיש"),
            LanguageOption("lb", "Luxembourgish", "Lëtzebuergesch"),
            LanguageOption("fy", "Frisian", "Frysk"),
            LanguageOption("co", "Corsican", "Corsu"),
            LanguageOption("be", "Belarusian", "Беларуская"),
            LanguageOption("tt", "Tatar", "Татар"),
            LanguageOption("ba", "Bashkir", "Башҡорт"),
            LanguageOption("gn", "Guarani", "Avañe'ẽ"),
            LanguageOption("qu", "Quechua", "Runasimi"),
            LanguageOption("ay", "Aymara", "Aymar aru"),
            LanguageOption("ilo", "Ilocano", "Ilokano"),
            LanguageOption("war", "Waray", "Winaray"),
            LanguageOption("pam", "Kapampangan", "Kapampangan"),
            LanguageOption("bcl", "Bikol", "Bikol"),
        )

        val all: List<LanguageOption> = listOf(worldLanguages.first()) + indianLanguages + worldLanguages.drop(1)

        fun byCode(code: String): LanguageOption =
            all.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: worldLanguages.first()
    }
}

data class ChartRegion(val code: String, val label: String, val flag: String) {
    companion object {
        val all = listOf(
            ChartRegion("in", "India", "🇮🇳"),
            ChartRegion("us", "United States", "🇺🇸"),
            ChartRegion("gb", "United Kingdom", "🇬🇧"),
            ChartRegion("jp", "Japan", "🇯🇵"),
            ChartRegion("kr", "South Korea", "🇰🇷"),
            ChartRegion("ca", "Canada", "🇨🇦"),
            ChartRegion("au", "Australia", "🇦🇺"),
            ChartRegion("de", "Germany", "🇩🇪"),
            ChartRegion("fr", "France", "🇫🇷"),
            ChartRegion("br", "Brazil", "🇧🇷"),
        )
    }
}

data class AppSettings(
    val lyricsSources: List<LyricsSourceConfig> = LyricsSourceConfig.defaults(),
    val prioritizeSyllableLyrics: Boolean = true,
    val showRomanization: Boolean = true,
    val showTranslation: Boolean = false,
    val translationLanguageCode: String = "en",
    val recognitionEngine: RecognitionEngine = RecognitionEngine.SHAZAM_FREE,
    val auddApiToken: String = "",
    val betterLyricsApiKey: String = "",
    val geminiApiKey: String = "",
    val discogsToken: String = "",
    val lastFmApiKey: String = "",
    val musixmatchApiKey: String = "",
    val chartCountryCode: String = "in",
    val autoPlayPreview: Boolean = false,
    val hapticFeedback: Boolean = true,
    val longSyncEnabled: Boolean = false,
    val autoSyncEnabled: Boolean = false,
    val popupGlassTheme: PopupGlassTheme = PopupGlassTheme.SMOKY,
    val popupCompactLyrics: Boolean = false,
    val popupSafeZone: Boolean = true,
    val glassBlurLevel: Float = 24f,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
)

enum class AppThemeMode(val id: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromId(id: String): AppThemeMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: SYSTEM
    }
}

enum class PopupGlassTheme(val id: String, val label: String) {
    SMOKY("smoky", "Smoky Grey"),
    SLATE("slate", "Slate Mist"),
    PEARL("pearl", "Soft Pearl");

    companion object {
        fun fromId(id: String): PopupGlassTheme = when (id.lowercase()) {
            "smoky", "aurora" -> SMOKY
            "slate", "island" -> SLATE
            "pearl", "light" -> PEARL
            else -> SMOKY
        }
    }
}

data class CreditEntry(
    val role: String,
    val names: List<String> = emptyList(),
)

data class CreditSection(
    val title: String,
    val entries: List<CreditEntry>,
)

data class ArtistProfileLink(
    val label: String,
    val url: String,
    val isSocial: Boolean = true,
)

data class SongLookupLink(
    val label: String,
    val url: String,
)

data class ArtistMember(
    val name: String,
    val mbArtistId: String = "",
    val role: String = "",
    val imageUrl: String = "",
    val active: Boolean = true,
)

data class ArtistInfo(
    val name: String,
    val type: String = "",
    val realName: String = "",
    val birthDate: String = "",
    val memberRole: String = "",
    val origin: String = "",
    val activeSince: String = "",
    val genres: List<String> = emptyList(),
    val bio: String = "",
    val imageUrl: String = "",
    val heroImageUrl: String = "",
    val galleryUrls: List<String> = emptyList(),
    val mbArtistId: String = "",
    val deezerArtistId: String = "",
    val deezerFans: Long = 0L,
    val deezerAlbums: Int = 0,
    val lastFmListeners: Long = 0L,
    val topTracks: List<TrackItem> = emptyList(),
    val members: List<ArtistMember> = emptyList(),
    val verified: Boolean = false,
    val profileLinks: List<ArtistProfileLink> = emptyList(),
)

data class SongInfoData(
    val trackId: String,
    val sections: List<CreditSection> = emptyList(),
    val artistInfo: ArtistInfo = ArtistInfo(""),
    val sourcesUsed: List<String> = emptyList(),
    val isrc: String = "",
    val quickSpecs: List<String> = emptyList(),
    val trivia: String = "",
    val musicVideoUrl: String = "",
    val lookupGroups: List<Pair<String, List<SongLookupLink>>> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
)

object SongCreditsSchema {
    const val CAT_SONGWRITING = "SONGWRITING & COMPOSITION"
    const val CAT_PERFORMANCE = "PERFORMANCE & VOCALS"
    const val CAT_PRODUCTION = "PRODUCTION & DIRECTION"
    const val CAT_ENGINEERING = "AUDIO ENGINEERING & TECHNICAL"
    const val CAT_RIGHTS = "RIGHTS, VISUALS & BUSINESS"

    val songwritingRoles = listOf(
        "Songwriter / Written By",
        "Composer / Music By",
        "Lyricist / Words By",
        "Arranger / Arranged By",
        "Orchestrator / Orchestrated By",
        "Beatmaker / Beats",
        "Programmed By / Sequenced By",
        "Sound Designer",
        "Translator / Adapted By",
        "Copyist / Transcription By",
    )

    val performanceRoles = listOf(
        "Primary Artist",
        "Featured Artist (feat.)",
        "Lead Vocals",
        "Backing Vocals / Harmony Vocals",
        "Session Musician / Instrumentalist",
        "Choir / Ensemble",
        "Rap / MC",
    )

    val productionRoles = listOf(
        "Record Producer",
        "Executive Producer",
        "Vocal Producer",
        "Conductor / Music Director",
        "Remixer",
    )

    val engineeringRoles = listOf(
        "Recording / Tracking Engineer",
        "Mixing Engineer",
        "Mastering Engineer",
        "Assistant Engineer / Tape Op",
        "Audio Editor / Restoration",
    )

    val rightsRoles = listOf(
        "Publisher",
        "Record Label",
        "A&R / Management",
        "Art Director / Cover Designer",
        "Photographer",
        "Liner Notes",
    )

    val allCategories: List<Pair<String, List<String>>> = listOf(
        CAT_SONGWRITING to songwritingRoles,
        CAT_PERFORMANCE to performanceRoles,
        CAT_PRODUCTION to productionRoles,
        CAT_ENGINEERING to engineeringRoles,
        CAT_RIGHTS to rightsRoles,
    )

    fun emptySections(
        primaryArtists: List<String> = emptyList(),
        featuredArtists: List<String> = emptyList(),
    ): List<CreditSection> = allCategories.map { (title, roles) ->
        CreditSection(
            title = title,
            entries = roles.map { role ->
                val seeded = when (role) {
                    "Primary Artist" -> primaryArtists
                    "Featured Artist (feat.)" -> featuredArtists
                    else -> emptyList()
                }
                CreditEntry(role = role, names = seeded)
            },
        )
    }
}

