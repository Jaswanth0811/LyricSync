package com.shazam.clone.data

import android.content.Context
import com.shazam.clone.model.AppSettings
import com.shazam.clone.model.AppThemeMode
import com.shazam.clone.model.LyricLine
import com.shazam.clone.model.LyricTimingType
import com.shazam.clone.model.LyricWord
import com.shazam.clone.model.LyricsAttribution
import com.shazam.clone.model.LyricsResult
import com.shazam.clone.model.LyricsSourceConfig
import com.shazam.clone.model.LyricsSourceId
import com.shazam.clone.model.PopupGlassTheme
import com.shazam.clone.model.RecognitionEngine
import com.shazam.clone.model.TrackItem
import org.json.JSONArray
import org.json.JSONObject

class Storage(context: Context) {
    private val prefs = context.getSharedPreferences("shazam_clone_prefs", Context.MODE_PRIVATE)
    private val lyricsPrefs = context.getSharedPreferences("shazam_clone_lyrics_cache", Context.MODE_PRIVATE)

    fun loadSettings(): AppSettings {
        val sources = loadSources()
        return AppSettings(
            lyricsSources = sources,
            prioritizeSyllableLyrics = prefs.getBoolean(KEY_PRIORITIZE_SYLLABLE, true),
            showRomanization = prefs.getBoolean(KEY_SHOW_ROMANIZATION, true),
            showTranslation = prefs.getBoolean(KEY_SHOW_TRANSLATION, false),
            translationLanguageCode = prefs.getString(KEY_TRANSLATION_LANG, "en").orEmpty().ifBlank { "en" },
            recognitionEngine = RecognitionEngine.fromId(
                prefs.getString(KEY_ENGINE, RecognitionEngine.SHAZAM_FREE.id).orEmpty()
            ),
            auddApiToken = prefs.getString(KEY_AUDD_TOKEN, "").orEmpty(),
            betterLyricsApiKey = prefs.getString(KEY_BL_KEY, "").orEmpty(),
            geminiApiKey = prefs.getString(KEY_GEMINI_KEY, "").orEmpty(),
            discogsToken = prefs.getString(KEY_DISCOGS_TOKEN, "").orEmpty(),
            lastFmApiKey = prefs.getString(KEY_LASTFM_KEY, "").orEmpty(),
            musixmatchApiKey = prefs.getString(KEY_MUSIXMATCH_KEY, "").orEmpty(),
            chartCountryCode = prefs.getString(KEY_CHART_COUNTRY, "in").orEmpty().ifBlank { "in" },
            autoPlayPreview = prefs.getBoolean(KEY_AUTO_PLAY, false),
            hapticFeedback = prefs.getBoolean(KEY_HAPTICS, true),
            longSyncEnabled = prefs.getBoolean(KEY_LONG_SYNC, prefs.getBoolean(KEY_AUTO_SHAZAM, false)),
            autoSyncEnabled = prefs.getBoolean(KEY_AUTO_SYNC, false),
            popupGlassTheme = PopupGlassTheme.fromId(prefs.getString(KEY_POPUP_THEME, PopupGlassTheme.SMOKY.id).orEmpty()),
            popupCompactLyrics = prefs.getBoolean(KEY_POPUP_COMPACT, false),
            popupSafeZone = prefs.getBoolean(KEY_POPUP_SAFE_ZONE, true),
            glassBlurLevel = prefs.getFloat(KEY_GLASS_BLUR, 24f).coerceIn(0f, 40f),
            themeMode = AppThemeMode.fromId(prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.id).orEmpty()),
        )
    }

    fun saveSettings(settings: AppSettings) {
        val arr = JSONArray()
        settings.lyricsSources.forEach { cfg ->
            arr.put(
                JSONObject()
                    .put("id", cfg.source.id)
                    .put("enabled", cfg.enabled)
            )
        }
        prefs.edit()
            .putString(KEY_SOURCES, arr.toString())
            .putBoolean(KEY_PRIORITIZE_SYLLABLE, settings.prioritizeSyllableLyrics)
            .putBoolean(KEY_SHOW_ROMANIZATION, settings.showRomanization)
            .putBoolean(KEY_SHOW_TRANSLATION, settings.showTranslation)
            .putString(KEY_TRANSLATION_LANG, settings.translationLanguageCode)
            .putString(KEY_ENGINE, settings.recognitionEngine.id)
            .putString(KEY_AUDD_TOKEN, settings.auddApiToken)
            .putString(KEY_BL_KEY, settings.betterLyricsApiKey)
            .putString(KEY_GEMINI_KEY, settings.geminiApiKey)
            .putString(KEY_DISCOGS_TOKEN, settings.discogsToken)
            .putString(KEY_LASTFM_KEY, settings.lastFmApiKey)
            .putString(KEY_MUSIXMATCH_KEY, settings.musixmatchApiKey)
            .putString(KEY_CHART_COUNTRY, settings.chartCountryCode)
            .putBoolean(KEY_AUTO_PLAY, settings.autoPlayPreview)
            .putBoolean(KEY_HAPTICS, settings.hapticFeedback)
            .putBoolean(KEY_LONG_SYNC, settings.longSyncEnabled)
            .putBoolean(KEY_AUTO_SYNC, settings.autoSyncEnabled)
            .putString(KEY_POPUP_THEME, settings.popupGlassTheme.id)
            .putBoolean(KEY_POPUP_COMPACT, settings.popupCompactLyrics)
            .putBoolean(KEY_POPUP_SAFE_ZONE, settings.popupSafeZone)
            .putFloat(KEY_GLASS_BLUR, settings.glassBlurLevel.coerceIn(0f, 40f))
            .putString(KEY_THEME_MODE, settings.themeMode.id)
            .apply()
    }

    private fun loadSources(): List<LyricsSourceConfig> {
        val raw = prefs.getString(KEY_SOURCES, null) ?: return LyricsSourceConfig.defaults()
        return try {
            val arr = JSONArray(raw)
            val parsed = mutableListOf<LyricsSourceConfig>()
            val seen = mutableSetOf<LyricsSourceId>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val source = LyricsSourceId.fromId(obj.optString("id")) ?: continue
                if (seen.add(source)) {
                    parsed.add(LyricsSourceConfig(source, obj.optBoolean("enabled", true)))
                }
            }
            // Append any missing newly added source at the end so all 11 always appear.
            LyricsSourceId.defaultOrder.forEach { src ->
                if (seen.add(src)) parsed.add(LyricsSourceConfig(src, enabled = true))
            }
            parsed
        } catch (_: Exception) {
            LyricsSourceConfig.defaults()
        }
    }

    fun loadHistory(): List<TrackItem> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        TrackItem(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            artist = o.optString("artist"),
                            album = o.optString("album"),
                            artworkUrl = o.optString("artworkUrl"),
                            previewUrl = o.optString("previewUrl"),
                            durationMs = o.optLong("durationMs"),
                            genre = o.optString("genre"),
                            releaseDate = o.optString("releaseDate"),
                            isrc = o.optString("isrc"),
                            shazamUrl = o.optString("shazamUrl"),
                            appleMusicUrl = o.optString("appleMusicUrl"),
                            recognizedAtMs = o.optLong("recognizedAtMs"),
                            recognizedOffsetSec = o.optDouble("recognizedOffsetSec", 0.0),
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveHistory(items: List<TrackItem>) {
        val arr = JSONArray()
        items.take(250).forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("album", t.album)
                    .put("artworkUrl", t.artworkUrl)
                    .put("previewUrl", t.previewUrl)
                    .put("durationMs", t.durationMs)
                    .put("genre", t.genre)
                    .put("releaseDate", t.releaseDate)
                    .put("isrc", t.isrc)
                    .put("shazamUrl", t.shazamUrl)
                    .put("appleMusicUrl", t.appleMusicUrl)
                    .put("recognizedAtMs", t.recognizedAtMs)
                    .put("recognizedOffsetSec", t.recognizedOffsetSec)
            )
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    fun loadRecentSearches(): List<String> {
        val raw = prefs.getString(KEY_RECENT_SEARCHES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveRecentSearches(items: List<String>) {
        val arr = JSONArray()
        items.take(12).forEach { arr.put(it) }
        prefs.edit().putString(KEY_RECENT_SEARCHES, arr.toString()).apply()
    }

    fun saveCachedLyrics(trackKey: String, sourceId: LyricsSourceId, result: LyricsResult) {
        val obj = JSONObject()
            .put("source", result.source.id)
            .put("timingType", result.timingType.name)
            .put("plainText", result.plainText)
            .put("isrc", result.isrc.orEmpty())
            .put("fetchedAtMs", result.fetchedAtMs)

        result.attribution?.let { attr ->
            obj.put(
                "attribution",
                JSONObject()
                    .put("label", attr.label)
                    .put("url", attr.url.orEmpty())
                    .put("submitterName", attr.submitterName.orEmpty())
                    .put("submitterUrl", attr.submitterUrl.orEmpty())
            )
        }

        val linesArr = JSONArray()
        result.lines.forEach { line ->
            val wordsArr = JSONArray()
            line.words.forEach { w ->
                wordsArr.put(
                    JSONObject()
                        .put("text", w.text)
                        .put("startMs", w.startMs)
                        .put("endMs", w.endMs)
                )
            }
            val rmWordsArr = JSONArray()
            line.romanizedWords.forEach { w ->
                rmWordsArr.put(
                    JSONObject()
                        .put("text", w.text)
                        .put("startMs", w.startMs)
                        .put("endMs", w.endMs)
                )
            }
            linesArr.put(
                JSONObject()
                    .put("text", line.text)
                    .put("startMs", line.startMs)
                    .put("endMs", line.endMs)
                    .put("isBackground", line.isBackground)
                    .put("agent", line.agent.orEmpty())
                    .put("romanized", line.romanized.orEmpty())
                    .put("translated", line.translated.orEmpty())
                    .put("words", wordsArr)
                    .put("romanizedWords", rmWordsArr)
            )
        }
        obj.put("lines", linesArr)
        lyricsPrefs.edit().putString("v3::${trackKey}::${sourceId.id}", obj.toString()).apply()
    }

    fun loadCachedLyrics(trackKey: String, sourceId: LyricsSourceId): LyricsResult? {
        val raw = lyricsPrefs.getString("v3::${trackKey}::${sourceId.id}", null) ?: return null
        return try {
            val o = JSONObject(raw)
            val fetchedAt = o.optLong("fetchedAtMs", 0L)
            val timingType = runCatching {
                LyricTimingType.valueOf(o.optString("timingType", "PLAIN"))
            }.getOrDefault(LyricTimingType.PLAIN)

            // TTL: 24h for word/syllable, 10min for Unison (per Unison guidelines), 6h for line/plain
            val ttlMs = when {
                sourceId == LyricsSourceId.UNISON -> 10L * 60 * 1000
                timingType.isWordLevel -> 24L * 60 * 60 * 1000
                else -> 6L * 60 * 60 * 1000
            }
            if (System.currentTimeMillis() - fetchedAt > ttlMs) return null

            val linesArr = o.optJSONArray("lines") ?: JSONArray()
            val lines = buildList {
                for (i in 0 until linesArr.length()) {
                    val lo = linesArr.getJSONObject(i)
                    val wArr = lo.optJSONArray("words") ?: JSONArray()
                    val words = buildList {
                        for (j in 0 until wArr.length()) {
                            val wo = wArr.getJSONObject(j)
                            add(
                                LyricWord(
                                    text = wo.optString("text"),
                                    startMs = wo.optLong("startMs"),
                                    endMs = wo.optLong("endMs"),
                                )
                            )
                        }
                    }
                    val rmArr = lo.optJSONArray("romanizedWords") ?: JSONArray()
                    val rmWords = buildList {
                        for (j in 0 until rmArr.length()) {
                            val wo = rmArr.getJSONObject(j)
                            add(
                                LyricWord(
                                    text = wo.optString("text"),
                                    startMs = wo.optLong("startMs"),
                                    endMs = wo.optLong("endMs"),
                                )
                            )
                        }
                    }
                    add(
                        LyricLine(
                            text = lo.optString("text"),
                            startMs = lo.optLong("startMs"),
                            endMs = lo.optLong("endMs"),
                            words = words,
                            isBackground = lo.optBoolean("isBackground", false),
                            agent = lo.optString("agent").takeIf { it.isNotBlank() },
                            romanized = lo.optString("romanized").takeIf { it.isNotBlank() },
                            romanizedWords = rmWords,
                            translated = lo.optString("translated").takeIf { it.isNotBlank() },
                        )
                    )
                }
            }
            val attrObj = o.optJSONObject("attribution")
            val attr = attrObj?.let {
                LyricsAttribution(
                    label = it.optString("label"),
                    url = it.optString("url").takeIf { s -> s.isNotBlank() },
                    submitterName = it.optString("submitterName").takeIf { s -> s.isNotBlank() },
                    submitterUrl = it.optString("submitterUrl").takeIf { s -> s.isNotBlank() },
                )
            }
            LyricsResult(
                source = LyricsSourceId.fromId(o.optString("source")) ?: sourceId,
                timingType = timingType,
                lines = lines,
                plainText = o.optString("plainText"),
                attribution = attr,
                isrc = o.optString("isrc").takeIf { it.isNotBlank() },
                fetchedAtMs = fetchedAt,
            )
        } catch (_: Exception) {
            null
        }
    }

    fun saveTransformCache(key: String, lines: List<String>) {
        val arr = JSONArray()
        lines.forEach { arr.put(it) }
        lyricsPrefs.edit().putString("tx::$key", arr.toString()).apply()
    }

    fun loadTransformCache(key: String): List<String>? {
        val raw = lyricsPrefs.getString("tx::$key", null) ?: return null
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { arr.optString(it) }
        } catch (_: Exception) {
            null
        }
    }

    fun prependHistoryTrack(track: TrackItem) {
        val current = loadHistory()
        val next = (listOf(track) + current.filterNot {
            it.title.equals(track.title, ignoreCase = true) && it.artist.equals(track.artist, ignoreCase = true)
        }).take(250)
        saveHistory(next)
    }

    fun loadFollowedArtists(): Set<String> =
        prefs.getStringSet(KEY_FOLLOWED_ARTISTS, emptySet())?.toSet() ?: emptySet()

    fun setArtistFollowed(artistName: String, followed: Boolean): Set<String> {
        val key = artistName.trim().lowercase()
        val next = loadFollowedArtists().toMutableSet()
        if (followed) next.add(key) else next.remove(key)
        prefs.edit().putStringSet(KEY_FOLLOWED_ARTISTS, next).apply()
        return next
    }

    fun clearLyricsCache() {
        lyricsPrefs.edit().clear().apply()
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    companion object {
        private const val KEY_SOURCES = "lyrics_sources"
        private const val KEY_PRIORITIZE_SYLLABLE = "prioritize_syllable"
        private const val KEY_SHOW_ROMANIZATION = "show_romanization"
        private const val KEY_SHOW_TRANSLATION = "show_translation"
        private const val KEY_TRANSLATION_LANG = "translation_lang"
        private const val KEY_ENGINE = "recognition_engine"
        private const val KEY_AUDD_TOKEN = "audd_token"
        private const val KEY_BL_KEY = "betterlyrics_api_key"
        private const val KEY_GEMINI_KEY = "gemini_api_key"
        private const val KEY_DISCOGS_TOKEN = "discogs_token"
        private const val KEY_LASTFM_KEY = "lastfm_api_key"
        private const val KEY_MUSIXMATCH_KEY = "musixmatch_api_key"
        private const val KEY_CHART_COUNTRY = "chart_country"
        private const val KEY_AUTO_PLAY = "auto_play_preview"
        private const val KEY_HAPTICS = "haptic_feedback"
        private const val KEY_AUTO_SHAZAM = "auto_shazam"
        private const val KEY_LONG_SYNC = "long_sync_enabled"
        private const val KEY_AUTO_SYNC = "auto_sync_enabled"
        private const val KEY_POPUP_THEME = "popup_glass_theme"
        private const val KEY_POPUP_COMPACT = "popup_compact_lyrics"
        private const val KEY_POPUP_SAFE_ZONE = "popup_safe_zone"
        private const val KEY_GLASS_BLUR = "glass_blur_level"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_HISTORY = "shazam_history"
        private const val KEY_RECENT_SEARCHES = "recent_searches"
        private const val KEY_FOLLOWED_ARTISTS = "followed_artists"
    }
}
