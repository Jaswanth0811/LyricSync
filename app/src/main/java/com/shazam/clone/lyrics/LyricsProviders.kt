package com.shazam.clone.lyrics

import android.text.Html
import android.util.Base64
import com.shazam.clone.data.NetworkClient
import com.shazam.clone.model.LyricsAttribution
import com.shazam.clone.model.LyricsResult
import com.shazam.clone.model.LyricsSourceId
import com.shazam.clone.model.TrackItem
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.math.abs

object LyricsProviders {

    fun fetch(
        source: LyricsSourceId,
        track: TrackItem,
        betterLyricsApiKey: String = "",
    ): LyricsResult? {
        return try {
            when (source) {
                LyricsSourceId.BETTER_LYRICS_PORTATO -> fetchBetterLyricsPortato(track, betterLyricsApiKey)
                LyricsSourceId.LRC_RED -> fetchLrcRed(track)
                LyricsSourceId.BINI_LYRICS -> fetchBiniLyrics(track)
                LyricsSourceId.BETTER_LYRICS -> fetchBetterLyrics(track, betterLyricsApiKey)
                LyricsSourceId.LYRICS_PLUS -> fetchLyricsPlus(track)
                LyricsSourceId.UNISON -> fetchUnison(track)
                LyricsSourceId.YOUTUBE_CAPTIONS -> fetchYouTubeCaptions(track)
                LyricsSourceId.YOUTUBE_MUSIC -> fetchYouTubeMusic(track)
                LyricsSourceId.KUGOU -> fetchKuGou(track)
                LyricsSourceId.LRCLIB -> fetchLrcLib(track)
                LyricsSourceId.GENIUS -> fetchGenius(track)
            }
        } catch (_: Exception) {
            null
        }
    }

    // 1. BetterLyrics Portato — QQ Music karaoke timings through BetterLyrics
    private fun fetchBetterLyricsPortato(track: TrackItem, apiKey: String): LyricsResult? {
        val headers = if (apiKey.isNotBlank()) mapOf("X-API-Key" to apiKey.trim()) else emptyMap()
        val s = enc(track.title)
        val a = enc(primaryArtist(track.artist))
        val al = enc(track.album)
        val d = if (track.durationMs > 0) (track.durationMs / 1000).toString() else ""
        val hosts = listOf("https://api.betterlyrics.org", "https://lyrics-api.boidu.dev")
        for (host in hosts) {
            val urls = buildList {
                if (al.isNotBlank() && d.isNotBlank()) add("$host/qq/getLyrics?s=$s&a=$a&al=$al&d=$d")
                if (d.isNotBlank()) add("$host/qq/getLyrics?s=$s&a=$a&d=$d")
                add("$host/qq/getLyrics?s=$s&a=$a")
            }
            for (url in urls) {
                val resp = NetworkClient.getString(url, headers)
                if (!resp.success || resp.body.isBlank()) continue
                val parsed = parseBetterLyricsPayload(resp.body, LyricsSourceId.BETTER_LYRICS_PORTATO, "BetterLyrics Portato")
                if (parsed != null) return parsed
            }
        }
        return null
    }

    // 2. lrc.red — Apple timings by recording, syllable by syllable
    private fun fetchLrcRed(track: TrackItem): LyricsResult? {
        val isrc = track.isrc.ifBlank { resolveIsrcFromBinimum(track).orEmpty() }
        if (isrc.isBlank()) return null
        val url = "https://lrc.red/s/${enc(isrc)}.ttml"
        val resp = NetworkClient.getString(
            url,
            headers = mapOf("User-Agent" to NetworkClient.USER_AGENT),
        )
        if (!resp.success || resp.body.isBlank()) return null
        return LyricsParsers.parseTtml(
            ttmlXml = resp.body,
            source = LyricsSourceId.LRC_RED,
            attribution = LyricsAttribution(label = "lrc.red", url = "https://lrc.red/s/$isrc"),
            isrc = isrc,
        )
    }

    // 3. BiniLyrics — The same Apple timings, matched on the recording itself
    private fun fetchBiniLyrics(track: TrackItem): LyricsResult? {
        val best = queryBinimumCandidate(track) ?: return null
        val lyricsUrl = best.optString("lyricsUrl")
        if (lyricsUrl.isBlank()) return null
        val isrc = best.optString("isrc").takeIf { it.isNotBlank() }
        val resp = NetworkClient.getString(lyricsUrl)
        if (!resp.success || resp.body.isBlank()) return null
        val attr = if (lyricsUrl.contains("lrc.red")) {
            LyricsAttribution("BiniLyrics · lrc.red", isrc?.let { "https://lrc.red/s/$it" } ?: "https://lrc.red")
        } else {
            LyricsAttribution("BiniLyrics", "https://binimum.org")
        }
        return LyricsParsers.parseTtml(resp.body, LyricsSourceId.BINI_LYRICS, attr, isrc)
    }

    // 4. BetterLyrics — Apple Music timings, word by word
    private fun fetchBetterLyrics(track: TrackItem, apiKey: String): LyricsResult? {
        val headers = if (apiKey.isNotBlank()) mapOf("X-API-Key" to apiKey.trim()) else emptyMap()
        val s = enc(track.title)
        val a = enc(primaryArtist(track.artist))
        val al = enc(track.album)
        val d = if (track.durationMs > 0) (track.durationMs / 1000).toString() else ""
        val hosts = listOf("https://api.betterlyrics.org", "https://lyrics-api.boidu.dev")
        for (host in hosts) {
            val urls = buildList {
                if (al.isNotBlank() && d.isNotBlank()) add("$host/getLyrics?s=$s&a=$a&al=$al&d=$d")
                add("$host/getLyrics?s=$s&a=$a")
            }
            for (url in urls) {
                val resp = NetworkClient.getString(url, headers)
                if (!resp.success || resp.body.isBlank()) continue
                val parsed = parseBetterLyricsPayload(resp.body, LyricsSourceId.BETTER_LYRICS, "BetterLyrics")
                if (parsed != null) return parsed
            }
        }
        return null
    }

    private fun parseBetterLyricsPayload(
        body: String,
        source: LyricsSourceId,
        label: String,
    ): LyricsResult? {
        val trimmed = body.trim()
        if (trimmed.startsWith("<")) {
            return LyricsParsers.parseTtml(trimmed, source, LyricsAttribution(label, "https://betterlyrics.org"))
        }
        val json = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
        val ttml = json.optString("ttml").ifBlank { json.optString("lyrics") }
        if (ttml.isBlank()) return null
        return if (ttml.trimStart().startsWith("<")) {
            LyricsParsers.parseTtml(ttml, source, LyricsAttribution(label, "https://betterlyrics.org"))
        } else {
            LyricsParsers.parseLrc(ttml, source, LyricsAttribution(label, "https://betterlyrics.org"))
                ?: LyricsParsers.parsePlainText(ttml, source, LyricsAttribution(label, "https://betterlyrics.org"))
        }
    }

    // 5. LyricsPlus — Syllable by syllable, on community mirrors
    private fun fetchLyricsPlus(track: TrackItem): LyricsResult? {
        val t = enc(track.title)
        val a = enc(primaryArtist(track.artist))
        val al = enc(track.album)
        val d = if (track.durationMs > 0) (track.durationMs / 1000).toString() else ""
        val mirrors = listOf(
            "https://lyricsplus.binimum.org",
            "https://lyricsplus.atomix.one",
        )
        for (mirror in mirrors) {
            val query = buildString {
                append("$mirror/v2/lyrics/get?title=$t&artist=$a")
                if (al.isNotBlank()) append("&album=$al")
                if (d.isNotBlank()) append("&duration=$d")
            }
            val resp = NetworkClient.getString(query)
            if (!resp.success || resp.body.isBlank()) continue
            val parsed = LyricsParsers.parseLyricsPlusJson(resp.body, LyricsSourceId.LYRICS_PLUS)
            if (parsed != null) {
                val srcUrl = runCatching {
                    JSONObject(resp.body).optJSONObject("metadata")?.optString("sourceUrl").orEmpty()
                }.getOrDefault("")
                if (srcUrl.contains("lrc.red/s/", ignoreCase = true)) {
                    val ttmlUrl = if (srcUrl.endsWith(".ttml", ignoreCase = true)) srcUrl else "$srcUrl.ttml"
                    val ttmlResp = NetworkClient.getString(
                        ttmlUrl,
                        headers = mapOf("User-Agent" to NetworkClient.USER_AGENT),
                    )
                    if (ttmlResp.success && ttmlResp.body.isNotBlank()) {
                        val isrc = ttmlUrl.substringAfterLast("/").removeSuffix(".ttml").takeIf { it.isNotBlank() }
                        val upgraded = LyricsParsers.parseTtml(
                            ttmlXml = ttmlResp.body,
                            source = LyricsSourceId.LYRICS_PLUS,
                            attribution = parsed.attribution,
                            isrc = isrc,
                        )
                        if (upgraded != null) return upgraded
                    }
                }
                return parsed
            }
        }
        return null
    }

    // 6. Unison — Contributed by listeners, with required submitter attribution
    private fun fetchUnison(track: TrackItem): LyricsResult? {
        val song = enc(track.title)
        val artist = enc(primaryArtist(track.artist))
        val album = enc(track.album)
        val dur = if (track.durationMs > 0) "&duration=${track.durationMs / 1000}" else ""
        val hosts = listOf("https://unison.betterlyrics.org", "https://unison.boidu.dev")
        for (host in hosts) {
            val url = "$host/lyrics?song=$song&artist=$artist" +
                (if (album.isNotBlank()) "&album=$album" else "") + dur
            val resp = NetworkClient.getString(url)
            if (!resp.success || resp.body.isBlank()) continue
            val root = runCatching { JSONObject(resp.body) }.getOrNull() ?: continue
            if (!root.optBoolean("success", false)) continue
            val data = root.optJSONObject("data") ?: continue
            val lyricsRaw = data.optString("lyrics")
            if (lyricsRaw.isBlank()) continue
            val videoId = data.optString("videoId")
            val songUrl = if (videoId.isNotBlank()) {
                "https://unison.betterlyrics.org/song/$videoId"
            } else {
                "https://unison.betterlyrics.org"
            }
            val subObj = data.optJSONObject("submitter")
            val subName = subObj?.optString("displayName")?.takeIf { it.isNotBlank() }
            val subKey = subObj?.optString("keyId")?.takeIf { it.isNotBlank() }
            val subUrl = subKey?.let { "https://unison.betterlyrics.org/curator/$it" }
            val attr = LyricsAttribution(
                label = "Lyrics from Unison",
                url = songUrl,
                submitterName = subName,
                submitterUrl = subUrl,
            )
            val parsed = when {
                lyricsRaw.trimStart().startsWith("<") ->
                    LyricsParsers.parseTtml(lyricsRaw, LyricsSourceId.UNISON, attr)
                lyricsRaw.contains("[") && lyricsRaw.contains("]") ->
                    LyricsParsers.parseLrc(lyricsRaw, LyricsSourceId.UNISON, attr)
                else ->
                    LyricsParsers.parsePlainText(lyricsRaw, LyricsSourceId.UNISON, attr)
            }
            if (parsed != null) return parsed
        }
        return null
    }

    // 7. YouTube captions — Timed captions matched to the exact playing video
    private fun fetchYouTubeCaptions(track: TrackItem): LyricsResult? {
        val query = "${track.title} ${primaryArtist(track.artist)} official audio"
        val searchPayload = JSONObject()
            .put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB").put("clientVersion", "2.20250101.00.00")))
            .put("query", query)
            .toString()
        val searchRes = NetworkClient.postBody(
            "https://www.youtube.com/youtubei/v1/search?prettyPrint=false",
            searchPayload.toRequestBody("application/json".toMediaType()),
        )
        if (!searchRes.success) return null
        val videoId = Regex(""""videoId":"([A-Za-z0-9_-]{11})"""").find(searchRes.body)?.groupValues?.get(1)
            ?: return null

        val watchRes = NetworkClient.getString(
            "https://www.youtube.com/watch?v=$videoId",
            headers = mapOf("Accept-Language" to "en-US,en;q=0.9"),
        )
        if (!watchRes.success) return null
        val baseUrlMatch = Regex(""""captionTracks":\[.*?"baseUrl":"([^"]+)"""").find(watchRes.body)
            ?: return null
        val captionUrl = baseUrlMatch.groupValues[1]
            .replace("\\u0026", "&")
            .replace("\\/", "/")
        val json3Url = if (captionUrl.contains("fmt=")) {
            captionUrl.replace(Regex("fmt=[^&]+"), "fmt=json3")
        } else {
            "$captionUrl&fmt=json3"
        }
        val capRes = NetworkClient.getString(json3Url)
        if (!capRes.success) return null
        return LyricsParsers.parseYouTubeJson3(capRes.body, LyricsSourceId.YOUTUBE_CAPTIONS)
    }

    // 8. YouTube Music — Timed lyrics from the playing video's Lyrics tab
    private fun fetchYouTubeMusic(track: TrackItem): LyricsResult? {
        val clientCtx = JSONObject()
            .put("client", JSONObject()
                .put("clientName", "WEB_REMIX")
                .put("clientVersion", "1.20250101.01.00")
                .put("hl", "en")
                .put("gl", "US")
            )
        val searchBody = JSONObject()
            .put("context", clientCtx)
            .put("query", "${track.title} ${primaryArtist(track.artist)}")
            .toString()
        val searchRes = NetworkClient.postBody(
            "https://music.youtube.com/youtubei/v1/search?prettyPrint=false",
            searchBody.toRequestBody("application/json".toMediaType()),
            headers = mapOf("Origin" to "https://music.youtube.com"),
        )
        if (!searchRes.success) return null
        val videoId = Regex(""""videoId":"([A-Za-z0-9_-]{11})"""").find(searchRes.body)?.groupValues?.get(1)
            ?: return null

        val nextBody = JSONObject()
            .put("context", clientCtx)
            .put("videoId", videoId)
            .toString()
        val nextRes = NetworkClient.postBody(
            "https://music.youtube.com/youtubei/v1/next?prettyPrint=false",
            nextBody.toRequestBody("application/json".toMediaType()),
            headers = mapOf("Origin" to "https://music.youtube.com"),
        )
        if (!nextRes.success) return null
        val browseId = Regex(""""browseId":"(MPLYt_[^"]+)"""").find(nextRes.body)?.groupValues?.get(1)
            ?: return null

        val browseBody = JSONObject()
            .put("context", clientCtx)
            .put("browseId", browseId)
            .toString()
        val browseRes = NetworkClient.postBody(
            "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
            browseBody.toRequestBody("application/json".toMediaType()),
            headers = mapOf("Origin" to "https://music.youtube.com"),
        )
        if (!browseRes.success) return null
        val textMatch = Regex(""""musicDescriptionShelfRenderer":\{"description":\{"runs":\[\{"text":"([^"]+)"""").find(browseRes.body)
            ?: return null
        val unescaped = textMatch.groupValues[1]
            .replace("\\n", "\n")
            .replace("\\r", "")
            .replace("\\\"", "\"")
        return LyricsParsers.parsePlainText(
            unescaped,
            LyricsSourceId.YOUTUBE_MUSIC,
            LyricsAttribution("YouTube Music", "https://music.youtube.com/watch?v=$videoId"),
        )
    }

    // 9. KuGou — Whole lines, strong outside the English catalogue
    private fun fetchKuGou(track: TrackItem): LyricsResult? {
        val keyword = "${track.title} ${primaryArtist(track.artist)}".trim()
        val durMs = if (track.durationMs > 0) track.durationMs else 210_000L
        val songSearchRes = NetworkClient.getString(
            "https://mobileservice.kugou.com/api/v3/search/song?format=json&keyword=${enc(keyword)}&page=1&pagesize=5"
        )
        var bestHash = ""
        if (songSearchRes.success) {
            val infoArr = runCatching { JSONObject(songSearchRes.body) }
                .getOrNull()?.optJSONObject("data")?.optJSONArray("info")
            if (infoArr != null && infoArr.length() > 0) {
                var bestDiff = Long.MAX_VALUE
                for (i in 0 until infoArr.length()) {
                    val item = infoArr.optJSONObject(i) ?: continue
                    val hash = item.optString("hash")
                    val d = item.optLong("duration", 0L) * 1000L
                    val diff = if (d > 0 && track.durationMs > 0) abs(d - track.durationMs) else 0L
                    if (hash.isNotBlank() && diff < bestDiff) {
                        bestDiff = diff
                        bestHash = hash
                    }
                }
            }
        }
        val hashParam = if (bestHash.isNotBlank()) "&hash=$bestHash" else ""
        val lyrSearchRes = NetworkClient.getString(
            "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=${enc(keyword)}&duration=$durMs$hashParam"
        )
        if (!lyrSearchRes.success) return null
        val candidates = runCatching { JSONObject(lyrSearchRes.body) }
            .getOrNull()?.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null

        val bestCand = chooseBestKuGouCandidate(candidates, track) ?: return null
        val id = bestCand.optString("id")
        val accessKey = bestCand.optString("accesskey")
        if (id.isBlank() || accessKey.isBlank()) return null

        val dlRes = NetworkClient.getString(
            "https://lyrics.kugou.com/download?ver=1&client=pc&id=$id&accesskey=$accessKey&fmt=lrc&charset=utf8"
        )
        if (!dlRes.success) return null
        val b64 = runCatching { JSONObject(dlRes.body) }.getOrNull()?.optString("content").orEmpty()
        if (b64.isBlank()) return null
        val decoded = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
        return LyricsParsers.parseLrc(decoded, LyricsSourceId.KUGOU, LyricsAttribution("KuGou"))
    }

    // 10. LRCLIB — Whole lines only, and always up
    private fun fetchLrcLib(track: TrackItem): LyricsResult? {
        val artist = primaryArtist(track.artist)
        val exactUrl = buildString {
            append("https://lrclib.net/api/get?artist_name=${enc(artist)}&track_name=${enc(track.title)}")
            if (track.album.isNotBlank()) append("&album_name=${enc(track.album)}")
            if (track.durationMs > 0) append("&duration=${track.durationMs / 1000}")
        }
        val exactRes = NetworkClient.getString(exactUrl)
        if (exactRes.success && exactRes.body.isNotBlank()) {
            parseLrcLibObject(runCatching { JSONObject(exactRes.body) }.getOrNull())?.let { return it }
        }
        val searchRes = NetworkClient.getString(
            "https://lrclib.net/api/search?q=${enc("${track.title} $artist")}"
        )
        if (!searchRes.success) return null
        val arr = runCatching { JSONArray(searchRes.body) }.getOrNull() ?: return null
        if (arr.length() == 0) return null
        var bestSynced: JSONObject? = null
        var bestPlain: JSONObject? = null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("syncedLyrics").isNotBlank() && bestSynced == null) bestSynced = o
            if (o.optString("plainLyrics").isNotBlank() && bestPlain == null) bestPlain = o
        }
        return parseLrcLibObject(bestSynced ?: bestPlain)
    }

    private fun parseLrcLibObject(o: JSONObject?): LyricsResult? {
        if (o == null) return null
        val synced = o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        val plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
        val attr = LyricsAttribution("LRCLIB", "https://lrclib.net")
        if (synced != null) {
            LyricsParsers.parseLrc(synced, LyricsSourceId.LRCLIB, attr)?.let { return it }
        }
        if (plain != null) {
            return LyricsParsers.parsePlainText(plain, LyricsSourceId.LRCLIB, attr)
        }
        return null
    }

    // 11. Genius — Plain text fallback, massive web catalogue
    private fun fetchGenius(track: TrackItem): LyricsResult? {
        val q = "${track.title} ${primaryArtist(track.artist)}"
        val searchRes = NetworkClient.getString(
            "https://genius.com/api/search/multi?q=${enc(q)}",
            headers = mapOf("Accept" to "application/json"),
        )
        if (!searchRes.success) return null
        val sections = runCatching { JSONObject(searchRes.body) }
            .getOrNull()?.optJSONObject("response")?.optJSONArray("sections") ?: return null
        var songUrl = ""
        for (i in 0 until sections.length()) {
            val sec = sections.optJSONObject(i) ?: continue
            if (sec.optString("type") == "song") {
                val hits = sec.optJSONArray("hits") ?: continue
                songUrl = hits.optJSONObject(0)?.optJSONObject("result")?.optString("url").orEmpty()
                if (songUrl.isNotBlank()) break
            }
        }
        if (songUrl.isBlank()) return null
        val pageRes = NetworkClient.getString(songUrl)
        if (!pageRes.success) return null

        val containerRegex = Regex("""<div[^>]*data-lyrics-container="true"[^>]*>(.*?)</div>""", setOf(RegexOption.DOT_MATCHES_ALL))
        val chunks = containerRegex.findAll(pageRes.body).map { it.groupValues[1] }.toList()
        if (chunks.isEmpty()) return null
        val text = chunks.joinToString("\n") { html ->
            val withNewlines = html
                .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<[^>]+>"), "")
            Html.fromHtml(withNewlines, Html.FROM_HTML_MODE_LEGACY).toString()
        }.lines()
            .filterNot { it.trim().startsWith("[") && it.trim().endsWith("]") && it.length < 35 && it.contains(":") }
            .joinToString("\n")
            .trim()
        return LyricsParsers.parsePlainText(
            text,
            LyricsSourceId.GENIUS,
            LyricsAttribution("Genius", songUrl),
        )
    }

    private fun resolveIsrcFromBinimum(track: TrackItem): String? {
        return queryBinimumCandidate(track)?.optString("isrc")?.takeIf { it.isNotBlank() }
    }

    private fun queryBinimumCandidate(track: TrackItem): JSONObject? {
        val url = buildString {
            append("https://lyrics-api.binimum.org/getLyrics?title=${enc(track.title)}&artist=${enc(primaryArtist(track.artist))}")
            if (track.album.isNotBlank()) append("&album=${enc(track.album)}")
            if (track.durationMs > 0) append("&duration=${track.durationMs / 1000}")
        }
        val resp = NetworkClient.getString(url)
        if (!resp.success || resp.body.isBlank()) return null
        val arr = runCatching { JSONObject(resp.body) }.getOrNull()?.optJSONArray("results") ?: return null
        if (arr.length() == 0) return null
        val normTitle = normalize(track.title)
        val normArtist = normalize(primaryArtist(track.artist))
        val durSec = if (track.durationMs > 0) track.durationMs / 1000.0 else 0.0

        var bestObj: JSONObject? = null
        var bestScore = -1000
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            var score = 0
            val cTitle = normalize(c.optString("track_name"))
            val cArtist = normalize(c.optString("artist_name"))
            val cDur = c.optDouble("duration", 0.0)
            when {
                cTitle == normTitle -> score += 100
                cTitle.contains(normTitle) || normTitle.contains(cTitle) -> score += 45
                else -> score -= 80
            }
            if (cArtist.contains(normArtist) || normArtist.contains(cArtist)) score += 30
            if (durSec > 0 && cDur > 0) {
                val diff = abs(cDur - durSec)
                if (diff <= 3.0) score += 30
                else if (diff <= 8.0) score += 12
                else score -= 20
            }
            if (c.optString("timing_type").equals("word", ignoreCase = true) ||
                c.optString("timing_type").equals("syllable", ignoreCase = true)
            ) {
                score += 20
            }
            if (score > bestScore) {
                bestScore = score
                bestObj = c
            }
        }
        return if (bestScore >= 20) bestObj else null
    }

    private fun chooseBestKuGouCandidate(arr: JSONArray, track: TrackItem): JSONObject? {
        val normTitle = normalize(track.title)
        var best: JSONObject? = null
        var bestScore = Int.MIN_VALUE
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            var score = c.optInt("score", 0)
            val song = normalize(c.optString("song"))
            if (song == normTitle) score += 40
            else if (song.contains(normTitle)) score += 15
            val d = c.optLong("duration", 0L)
            if (d > 0 && track.durationMs > 0) {
                val diff = abs(d - track.durationMs)
                if (diff <= 3000) score += 30
                else if (diff <= 10_000) score += 10
                else score -= 25
            }
            if (score > bestScore) {
                bestScore = score
                best = c
            }
        }
        return best
    }

    private fun primaryArtist(artist: String): String =
        artist.split(",", "&", "feat.", "Feat.", "ft.", "x ").firstOrNull()?.trim().orEmpty().ifBlank { artist }

    private fun normalize(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9]"), "")

    private fun enc(s: String): String = URLEncoder.encode(s.trim(), "UTF-8")
}
