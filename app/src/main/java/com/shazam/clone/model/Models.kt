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

data class LanguageOption(val code: String, val label: String, val nativeName: String) {
    companion object {
        val all = listOf(
            LanguageOption("en", "English", "English"),
            LanguageOption("hi", "Hindi", "हिन्दी"),
            LanguageOption("te", "Telugu", "తెలుగు"),
            LanguageOption("ta", "Tamil", "தமிழ்"),
            LanguageOption("kn", "Kannada", "ಕನ್ನಡ"),
            LanguageOption("ml", "Malayalam", "മലയാളം"),
            LanguageOption("bn", "Bengali", "বাংলা"),
            LanguageOption("pa", "Punjabi", "ਪੰਜਾਬੀ"),
            LanguageOption("mr", "Marathi", "मराठी"),
            LanguageOption("gu", "Gujarati", "ગુજરાતી"),
            LanguageOption("ur", "Urdu", "اردو"),
            LanguageOption("es", "Spanish", "Español"),
            LanguageOption("fr", "French", "Français"),
            LanguageOption("de", "German", "Deutsch"),
            LanguageOption("ja", "Japanese", "日本語"),
            LanguageOption("ko", "Korean", "한국어"),
            LanguageOption("zh-CN", "Chinese", "中文"),
            LanguageOption("ar", "Arabic", "العربية"),
            LanguageOption("pt", "Portuguese", "Português"),
            LanguageOption("ru", "Russian", "Русский"),
            LanguageOption("it", "Italian", "Italiano"),
            LanguageOption("id", "Indonesian", "Bahasa"),
            LanguageOption("tr", "Turkish", "Türkçe"),
            LanguageOption("th", "Thai", "ไทย"),
            LanguageOption("vi", "Vietnamese", "Tiếng Việt"),
        )

        fun byCode(code: String): LanguageOption =
            all.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: all.first()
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

