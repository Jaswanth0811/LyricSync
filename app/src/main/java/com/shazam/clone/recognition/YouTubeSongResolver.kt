package com.shazam.clone.recognition

import com.shazam.clone.data.NetworkClient
import com.shazam.clone.model.TrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

data class YouTubeSongMatch(
    val videoId: String,
    val title: String,
    val channel: String,
    val durationMs: Long,
    val score: Int,
    val isOfficialAudio: Boolean,
)

/**
 * Resolves full songs strictly from YouTube Music / YouTube Innertube APIs (no API key needed).
 * Scores candidates carefully to pick studio songs / official audio tracks and reject
 * slowed/reverb/cover/karaoke/live/podcast uploads unless requested by the track title itself.
 * Returns an empty list if no confident song match exists so the UI can show "Song not available".
 */
object YouTubeSongResolver {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val cache = object : LinkedHashMap<String, List<YouTubeSongMatch>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<YouTubeSongMatch>>?): Boolean =
            size > 80
    }

    private val negativeKeywords = listOf(
        "slowed", "reverb", "sped up", "nightcore", "8d audio", "karaoke",
        "instrumental", "reaction", "cover", "tutorial", "piano cover",
        "guitar cover", "fancam", "concert", "live at", "live on", "live performance",
        "unplugged", "acoustic", "mashup", "parody", "ringtone", "trailer",
        "teaser", "behind the scenes", "interview", "podcast", "full album", "1 hour",
        "lo-fi", "lofi", "remix", "dj mix", "bass boosted",
    )

    private val positiveAudioKeywords = listOf(
        "official audio", "full audio", "audio)", "(audio", "[audio", "audio]",
        "topic", "official lyric", "lyric video", "lyrics",
    )

    private fun cacheKey(track: TrackItem): String =
        "${track.title.lowercase(Locale.ROOT).trim()}|${primaryArtist(track.artist).lowercase(Locale.ROOT).trim()}"

    fun clearCacheFor(track: TrackItem) {
        val key = cacheKey(track)
        synchronized(cache) {
            cache.remove(key)
        }
    }

    suspend fun findSongCandidates(
        track: TrackItem,
        forceRefresh: Boolean = false,
    ): List<YouTubeSongMatch> = withContext(Dispatchers.IO) {
        val key = cacheKey(track)
        if (forceRefresh) {
            synchronized(cache) { cache.remove(key) }
        } else {
            synchronized(cache) {
                cache[key]?.let { return@withContext it }
            }
        }

        val cleanTitle = cleanQueryTitle(track.title)
        val cleanArtist = primaryArtist(track.artist)
        val query = "$cleanTitle $cleanArtist".trim()
        if (query.isBlank()) return@withContext emptyList()

        val rawCandidates = mutableMapOf<String, YouTubeSongMatch>()

        // 1. YouTube Music Innertube Search (songs & official audio tracks)
        searchYouTubeMusic(query, track).forEach { match ->
            val prev = rawCandidates[match.videoId]
            if (prev == null || match.score > prev.score) {
                rawCandidates[match.videoId] = match
            }
        }

        // 2. YouTube Innertube Search targeted at official studio audio
        searchYouTube("$query official audio", track).forEach { match ->
            val prev = rawCandidates[match.videoId]
            if (prev == null || match.score > prev.score) {
                rawCandidates[match.videoId] = match
            }
        }

        // 3. Fallback: NewPipeExtractor YouTube search (resilient to Innertube schema changes)
        if (rawCandidates.values.none { it.score >= 38 }) {
            runCatching { searchWithNewPipe(query, track) }.getOrNull()?.forEach { match ->
                val prev = rawCandidates[match.videoId]
                if (prev == null || match.score > prev.score) {
                    rawCandidates[match.videoId] = match
                }
            }
        }

        // Keep only confident song matches, ranked best-first (up to 6 fallbacks if a stream refuses)
        val ranked = rawCandidates.values
            .filter { it.score >= 38 }
            .sortedWith(compareByDescending<YouTubeSongMatch> { it.isOfficialAudio }.thenByDescending { it.score })
            .take(6)

        if (ranked.isNotEmpty()) {
            synchronized(cache) {
                cache[key] = ranked
            }
        }
        ranked
    }

    private fun searchWithNewPipe(query: String, track: TrackItem): List<YouTubeSongMatch> {
        YouTubeFullSongPlayer.ensureNewPipeInitialized()
        val extractor = org.schabi.newpipe.extractor.ServiceList.YouTube.getSearchExtractor(query)
        extractor.fetchPage()
        return extractor.initialPage.items
            .filterIsInstance<org.schabi.newpipe.extractor.stream.StreamInfoItem>()
            .mapNotNull { item ->
                val vid = Regex("(?:v=|youtu\\.be/|/shorts/|/live/)([a-zA-Z0-9_-]{11})")
                    .find(item.url.orEmpty())?.groupValues?.getOrNull(1)
                    ?: return@mapNotNull null
                val title = item.name.orEmpty().trim()
                if (title.isBlank()) return@mapNotNull null
                val channel = item.uploaderName.orEmpty().trim()
                val durMs = if (item.duration > 0) item.duration * 1000L else 0L
                val isTopic = channel.contains("- Topic", ignoreCase = true)
                val score = scoreCandidate(
                    track = track,
                    candTitle = title,
                    candChannel = channel,
                    candDurMs = durMs,
                    isAtv = isTopic,
                    fromYtm = false,
                )
                YouTubeSongMatch(
                    videoId = vid,
                    title = title,
                    channel = channel,
                    durationMs = durMs,
                    score = score,
                    isOfficialAudio = isTopic || isOfficialAudioText(title, channel),
                )
            }
    }

    private fun searchYouTubeMusic(query: String, track: TrackItem): List<YouTubeSongMatch> {
        val payload = JSONObject()
            .put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "WEB_REMIX")
                        .put("clientVersion", "1.20250101.01.00")
                        .put("hl", "en")
                        .put("gl", "IN"),
                ),
            )
            .put("query", query)
            .toString()

        val resp = NetworkClient.postBody(
            url = "https://music.youtube.com/youtubei/v1/search",
            body = payload.toRequestBody(jsonMediaType),
            headers = mapOf(
                "Origin" to "https://music.youtube.com",
                "Referer" to "https://music.youtube.com/",
                "Content-Type" to "application/json",
            ),
            client = NetworkClient.recognitionHttp,
        )
        if (!resp.success || resp.body.isBlank()) return emptyList()

        val root = runCatching { JSONObject(resp.body) }.getOrNull() ?: return emptyList()
        val found = mutableListOf<YouTubeSongMatch>()
        walkYouTubeMusicJson(root, track, found)
        return found
    }

    private fun walkYouTubeMusicJson(node: Any?, track: TrackItem, out: MutableList<YouTubeSongMatch>) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("musicResponsiveListItemRenderer")?.let { item ->
                    parseYtmListItem(item, track)?.let { out.add(it) }
                }
                node.optJSONObject("musicCardShelfRenderer")?.let { card ->
                    parseYtmCardShelf(card, track)?.let { out.add(it) }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    walkYouTubeMusicJson(node.opt(k), track, out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    walkYouTubeMusicJson(node.opt(i), track, out)
                }
            }
        }
    }

    private fun parseYtmListItem(item: JSONObject, track: TrackItem): YouTubeSongMatch? {
        val videoId = item.optJSONObject("playlistItemData")?.optString("videoId").orEmpty()
            .ifBlank { findFirstVideoId(item.optJSONObject("overlay")) }
        if (videoId.length != 11) return null

        val itemRaw = item.toString()
        val isAtv = itemRaw.contains("MUSIC_VIDEO_TYPE_ATV")
        val isPodcast = itemRaw.contains("MUSIC_VIDEO_TYPE_PODCAST")
        if (isPodcast) return null

        val runsTexts = mutableListOf<String>()
        item.optJSONArray("flexColumns")?.let { cols ->
            for (i in 0 until cols.length()) {
                val runs = cols.optJSONObject(i)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")
                    ?.optJSONArray("runs") ?: continue
                val sb = StringBuilder()
                for (j in 0 until runs.length()) {
                    sb.append(runs.optJSONObject(j)?.optString("text").orEmpty())
                }
                val line = sb.toString().trim()
                if (line.isNotBlank()) runsTexts.add(line)
            }
        }
        val title = runsTexts.getOrNull(0).orEmpty()
        if (title.isBlank()) return null
        val subtitle = runsTexts.getOrNull(1).orEmpty()
        val durMs = parseDurationMsFromText(subtitle)

        val score = scoreCandidate(
            track = track,
            candTitle = title,
            candChannel = subtitle,
            candDurMs = durMs,
            isAtv = isAtv,
            fromYtm = true,
        )
        return YouTubeSongMatch(
            videoId = videoId,
            title = title,
            channel = subtitle,
            durationMs = durMs,
            score = score,
            isOfficialAudio = isAtv || isOfficialAudioText(title, subtitle),
        )
    }

    private fun parseYtmCardShelf(card: JSONObject, track: TrackItem): YouTubeSongMatch? {
        val videoId = findFirstVideoId(card.optJSONObject("onTap"))
            .ifBlank { findFirstVideoId(card.optJSONObject("buttons")) }
            .ifBlank { findFirstVideoId(card) }
        if (videoId.length != 11) return null

        val raw = card.toString()
        val isAtv = raw.contains("MUSIC_VIDEO_TYPE_ATV")
        val title = extractRunsText(card.optJSONObject("title"))
        if (title.isBlank()) return null
        val subtitle = extractRunsText(card.optJSONObject("subtitle"))
        val durMs = parseDurationMsFromText(subtitle)

        val score = scoreCandidate(
            track = track,
            candTitle = title,
            candChannel = subtitle,
            candDurMs = durMs,
            isAtv = isAtv,
            fromYtm = true,
        )
        return YouTubeSongMatch(
            videoId = videoId,
            title = title,
            channel = subtitle,
            durationMs = durMs,
            score = score,
            isOfficialAudio = isAtv || isOfficialAudioText(title, subtitle),
        )
    }

    private fun searchYouTube(query: String, track: TrackItem): List<YouTubeSongMatch> {
        val payload = JSONObject()
            .put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "WEB")
                        .put("clientVersion", "2.20250101.00.00")
                        .put("hl", "en")
                        .put("gl", "IN"),
                ),
            )
            .put("query", query)
            .toString()

        val resp = NetworkClient.postBody(
            url = "https://www.youtube.com/youtubei/v1/search",
            body = payload.toRequestBody(jsonMediaType),
            headers = mapOf(
                "Origin" to "https://www.youtube.com",
                "Referer" to "https://www.youtube.com/",
                "Content-Type" to "application/json",
            ),
            client = NetworkClient.recognitionHttp,
        )
        if (!resp.success || resp.body.isBlank()) return emptyList()

        val root = runCatching { JSONObject(resp.body) }.getOrNull() ?: return emptyList()
        val found = mutableListOf<YouTubeSongMatch>()
        walkYouTubeJson(root, track, found)
        return found
    }

    private fun walkYouTubeJson(node: Any?, track: TrackItem, out: MutableList<YouTubeSongMatch>) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("videoRenderer")?.let { vr ->
                    val vid = vr.optString("videoId")
                    val title = extractRunsText(vr.optJSONObject("title"))
                    val channel = extractRunsText(vr.optJSONObject("ownerText"))
                        .ifBlank { extractRunsText(vr.optJSONObject("longBylineText")) }
                    val durText = vr.optJSONObject("lengthText")?.optString("simpleText").orEmpty()
                    val durMs = parseDurationMsFromText(durText)
                    if (vid.length == 11 && title.isNotBlank()) {
                        val isTopic = channel.contains("- Topic", ignoreCase = true)
                        val score = scoreCandidate(
                            track = track,
                            candTitle = title,
                            candChannel = channel,
                            candDurMs = durMs,
                            isAtv = isTopic,
                            fromYtm = false,
                        )
                        out.add(
                            YouTubeSongMatch(
                                videoId = vid,
                                title = title,
                                channel = channel,
                                durationMs = durMs,
                                score = score,
                                isOfficialAudio = isTopic || isOfficialAudioText(title, channel),
                            )
                        )
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    walkYouTubeJson(node.opt(k), track, out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    walkYouTubeJson(node.opt(i), track, out)
                }
            }
        }
    }

    private fun scoreCandidate(
        track: TrackItem,
        candTitle: String,
        candChannel: String,
        candDurMs: Long,
        isAtv: Boolean,
        fromYtm: Boolean,
    ): Int {
        val tNorm = cleanQueryTitle(track.title).lowercase(Locale.ROOT)
        val aNorm = primaryArtist(track.artist).lowercase(Locale.ROOT)
        val cTitle = candTitle.lowercase(Locale.ROOT)
        val cChan = candChannel.lowercase(Locale.ROOT)
        val combined = "$cTitle $cChan"

        var score = 0
        if (fromYtm) score += 10
        if (isAtv) score += 35

        val titleTokens = tokenize(tNorm)
        val matchedTitleTokens = titleTokens.count { cTitle.contains(it) }
        if (titleTokens.isNotEmpty()) {
            val ratio = matchedTitleTokens.toFloat() / titleTokens.size.toFloat()
            score += (ratio * 55).toInt()
            if (ratio < 0.5f) score -= 50
        }
        if (tNorm.isNotBlank() && cTitle.contains(tNorm)) score += 20

        val artistTokens = tokenize(aNorm)
        val matchedArtistTokens = artistTokens.count { combined.contains(it) }
        if (artistTokens.isNotEmpty()) {
            if (matchedArtistTokens > 0) {
                score += (matchedArtistTokens.toFloat() / artistTokens.size.toFloat() * 30).toInt()
            } else {
                score -= 25
            }
        }

        if (cChan.contains("- topic")) score += 28
        if (cChan.contains("vevo")) score += 14
        if (positiveAudioKeywords.any { combined.contains(it) }) score += 22
        if (cTitle.contains("official video") || cTitle.contains("official mv")) score += 8

        // Penalize unwanted edits unless the track itself contains that keyword
        for (bad in negativeKeywords) {
            if (cTitle.contains(bad) && !tNorm.contains(bad)) {
                score -= 65
            }
        }
        if (cChan.contains("episode") || cTitle.contains("episode")) score -= 60

        // Duration sanity check
        if (candDurMs > 0L) {
            if (candDurMs < 45_000L || candDurMs > 12 * 60_000L) {
                score -= 50
            } else if (track.durationMs > 0L) {
                val diffSec = abs(candDurMs - track.durationMs) / 1000L
                when {
                    diffSec <= 4L -> score += 22
                    diffSec <= 12L -> score += 14
                    diffSec <= 25L -> score += 6
                    diffSec > 75L -> score -= 30
                }
            }
        }

        return score
    }

    private fun isOfficialAudioText(title: String, channel: String): Boolean {
        val c = "$title $channel".lowercase(Locale.ROOT)
        return c.contains("official audio") || c.contains("full audio") || c.contains("- topic")
    }

    private fun cleanQueryTitle(raw: String): String {
        return raw
            .replace(Regex("\\s*\\(feat\\.?[^)]*\\)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*\\[feat\\.?[^]]*]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*-\\s*Single$", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun primaryArtist(raw: String): String {
        return raw
            .substringBefore(",")
            .substringBefore("&")
            .substringBefore(" feat.")
            .substringBefore(" ft.")
            .trim()
    }

    private fun tokenize(s: String): List<String> =
        s.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 2 }

    private fun extractRunsText(obj: JSONObject?): String {
        val runs = obj?.optJSONArray("runs") ?: return obj?.optString("simpleText").orEmpty()
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun findFirstVideoId(obj: Any?): String {
        if (obj == null) return ""
        val match = Regex("\"videoId\"\\s*:\\s*\"([a-zA-Z0-9_-]{11})\"").find(obj.toString())
        return match?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun parseDurationMsFromText(text: String): Long {
        val m = Regex("(?:(\\d+):)?(\\d{1,2}):(\\d{2})").find(text) ?: return 0L
        val h = m.groupValues[1].toLongOrNull() ?: 0L
        val min = m.groupValues[2].toLongOrNull() ?: 0L
        val sec = m.groupValues[3].toLongOrNull() ?: 0L
        return (h * 3600L + min * 60L + sec) * 1000L
    }
}
