package com.shazam.clone.data

import com.shazam.clone.model.TrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

object CatalogRepository {

    suspend fun searchTracks(query: String, limit: Int = 25): List<TrackItem> =
        withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val res = NetworkClient.getString(
                "https://itunes.apple.com/search?term=$encoded&entity=song&limit=$limit"
            )
            if (!res.success) return@withContext emptyList()
            parseItunesResults(res.body)
        }

    suspend fun enrichTrack(track: TrackItem): TrackItem = withContext(Dispatchers.IO) {
        if (track.previewUrl.isNotBlank() && track.durationMs > 0L && track.album.isNotBlank()) {
            return@withContext track
        }
        val query = "${track.title} ${track.artist}".trim()
        val encoded = URLEncoder.encode(query, "UTF-8")
        val res = NetworkClient.getString(
            "https://itunes.apple.com/search?term=$encoded&entity=song&limit=5"
        )
        if (!res.success) return@withContext track
        val candidates = parseItunesResults(res.body)
        val best = candidates.firstOrNull {
            it.title.equals(track.title, ignoreCase = true) &&
                it.artist.contains(track.artist.substringBefore(",").trim(), ignoreCase = true)
        } ?: candidates.firstOrNull() ?: return@withContext track

        track.copy(
            album = track.album.ifBlank { best.album },
            artworkUrl = track.artworkUrl.ifBlank { best.artworkUrl },
            previewUrl = track.previewUrl.ifBlank { best.previewUrl },
            durationMs = if (track.durationMs > 0L) track.durationMs else best.durationMs,
            genre = track.genre.ifBlank { best.genre },
            releaseDate = track.releaseDate.ifBlank { best.releaseDate },
            appleMusicUrl = track.appleMusicUrl.ifBlank { best.appleMusicUrl },
        )
    }

    suspend fun fetchTopCharts(countryCode: String = "in", limit: Int = 30): List<TrackItem> =
        withContext(Dispatchers.IO) {
            val code = countryCode.lowercase().ifBlank { "in" }
            val rssRes = NetworkClient.getString(
                "https://rss.applemarketingtools.com/api/v2/$code/music/most-played/$limit/songs.json"
            )
            if (rssRes.success) {
                val parsed = parseAppleMarketingRss(rssRes.body)
                if (parsed.isNotEmpty()) return@withContext parsed
            }
            val fallback = NetworkClient.getString(
                "https://itunes.apple.com/$code/rss/topsongs/limit=$limit/json"
            )
            if (!fallback.success) return@withContext emptyList()
            parseItunesLegacyRss(fallback.body)
        }

    suspend fun fetchRelatedTracks(artist: String, excludeTitle: String): List<TrackItem> =
        withContext(Dispatchers.IO) {
            val cleanArtist = artist.split(",", "&", "feat.", "Feat.").firstOrNull()?.trim() ?: artist
            searchTracks(cleanArtist, limit = 15).filterNot {
                it.title.equals(excludeTitle, ignoreCase = true)
            }.take(10)
        }

    private fun parseItunesResults(json: String): List<TrackItem> {
        return try {
            val root = JSONObject(json)
            val arr = root.optJSONArray("results") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val title = o.optString("trackName")
                    val artist = o.optString("artistName")
                    if (title.isBlank() || artist.isBlank()) continue
                    add(
                        TrackItem(
                            id = "itunes_${o.optLong("trackId")}",
                            title = title,
                            artist = artist,
                            album = o.optString("collectionName"),
                            artworkUrl = o.optString("artworkUrl100"),
                            previewUrl = o.optString("previewUrl"),
                            durationMs = o.optLong("trackTimeMillis"),
                            genre = o.optString("primaryGenreName"),
                            releaseDate = o.optString("releaseDate").take(10),
                            appleMusicUrl = o.optString("trackViewUrl"),
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseAppleMarketingRss(json: String): List<TrackItem> {
        return try {
            val root = JSONObject(json)
            val arr = root.optJSONObject("feed")?.optJSONArray("results") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val title = o.optString("name")
                    val artist = o.optString("artistName")
                    if (title.isBlank() || artist.isBlank()) continue
                    val genres = o.optJSONArray("genres")
                    val firstGenre = genres?.optJSONObject(0)?.optString("name").orEmpty()
                    add(
                        TrackItem(
                            id = "chart_${o.optString("id")}",
                            title = title,
                            artist = artist,
                            artworkUrl = o.optString("artworkUrl100"),
                            genre = firstGenre,
                            releaseDate = o.optString("releaseDate"),
                            appleMusicUrl = o.optString("url"),
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseItunesLegacyRss(json: String): List<TrackItem> {
        return try {
            val root = JSONObject(json)
            val arr = root.optJSONObject("feed")?.optJSONArray("entry") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val title = o.optJSONObject("im:name")?.optString("label").orEmpty()
                    val artist = o.optJSONObject("im:artist")?.optString("label").orEmpty()
                    if (title.isBlank() || artist.isBlank()) continue
                    val images = o.optJSONArray("im:image")
                    val art = images?.optJSONObject(images.length() - 1)?.optString("label").orEmpty()
                    val album = o.optJSONObject("im:collection")
                        ?.optJSONObject("im:name")?.optString("label").orEmpty()
                    val genre = o.optJSONObject("category")
                        ?.optJSONObject("attributes")?.optString("label").orEmpty()
                    val id = o.optJSONObject("id")
                        ?.optJSONObject("attributes")?.optString("im:id").orEmpty()
                    val url = o.optJSONObject("id")?.optString("label").orEmpty()
                    add(
                        TrackItem(
                            id = "chart_$id",
                            title = title,
                            artist = artist,
                            album = album,
                            artworkUrl = art,
                            genre = genre,
                            appleMusicUrl = url,
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
