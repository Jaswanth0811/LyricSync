package com.shazam.clone.data

import com.shazam.clone.model.AppSettings
import com.shazam.clone.model.ArtistInfo
import com.shazam.clone.model.ArtistMember
import com.shazam.clone.model.ArtistProfileLink
import com.shazam.clone.model.CreditEntry
import com.shazam.clone.model.CreditSection
import com.shazam.clone.model.SongCreditsSchema
import com.shazam.clone.model.SongInfoData
import com.shazam.clone.model.SongLookupLink
import com.shazam.clone.model.TrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Multi-source Song Credits, Artist Information, Profile Links, and Registry Lookup aggregator.
 *
 * PRIORITY ORDER:
 * 1. **MusicBrainz WS/2 (Priority #1)** — fed by track/Deezer/LyricsPlus/Binimum ISRC AND
 *    TheAudioDB MusicBrainz IDs (`strMusicBrainzID` / `strMusicBrainzArtistID`), querying recording,
 *    work, up to 2 releases, and artist relations mapped into all 33 credit roles.
 * 2. **Free Live Sources (zero API keys)**:
 *    - JioSaavn (`music`, `lyricist`, `singer`, `featured_artists`, `label`, `copyright`, `trivia`, `language`, quality)
 *    - TheAudioDB (`key=123`: label, bio, country, formed year, website, Facebook, X, YouTube MV, MBIDs)
 *    - Lyrics Databases (`LyricsPlus` `metadata.songWriters` / `sourceUrl` ISRC / `language`, `lrc.red` TTML `<songwriters>`)
 *    - Deezer (`contributors`, `label`, `isrc`, `bpm`, artist link/pic)
 *    - Apple iTunes (`copyright`/label/publisher, Apple Music artist link, genre)
 *    - Wikidata & Wikipedia (song infobox wikitext, artist bio, portrait, `prop=extlinks&ellimit=500`)
 *    - Genius public API (best-effort on mobile IPs: writers, producers, custom_performances, socials)
 * 3. **Optional Token APIs (enabled automatically when the user adds keys in Settings)**:
 *    - Discogs API (`extraartists` liner-note credits, labels, publishers)
 *    - Last.fm API (tags & rich wiki bio)
 *    - Musixmatch API (label/copyright/genre)
 * 4. **Pre-filled 1-Tap Lookup Links** for every requested Metadata site, Regional/Streaming platform,
 *    Official Registry (SoundExchange ISRC, ASCAP, BMI, IPRS), and Audio Recognition/Web Search tool.
 */
object SongInfoRepository {

    private const val MB_USER_AGENT = "LyricSync/1.0.1.1 (https://github.com/Jaswanth0811/LyricSync; android)"
    private val GLOBAL_CONNECT_LABELS = setOf(
        // Global Social & Web
        "Official Website",
        "Instagram",
        "YouTube",
        "TikTok",
        "X (Twitter)",
        "Facebook",
        "Threads",
        // Global Streaming & Main Databases
        "Spotify",
        "Apple Music",
        "SoundCloud",
        "Bandcamp",
        "Deezer",
        "Tidal",
        "Wikipedia",
        "Genius",
    )
    private val mbMutex = Mutex()
    private var lastMbRequestMs = 0L

    private val memoryCache = ConcurrentHashMap<String, SongInfoData>()
    private val artistProfileCache = ConcurrentHashMap<String, ArtistInfo>()

    fun seedImmediate(track: TrackItem): SongInfoData {
        val (primaries, featured) = splitArtists(track.artist, track.title)
        val initialGenres = listOfNotNull(track.genre.takeIf { it.isNotBlank() })
        return SongInfoData(
            trackId = track.id,
            sections = SongCreditsSchema.emptySections(primaries, featured),
            artistInfo = ArtistInfo(
                name = primaries.firstOrNull() ?: track.artist,
                genres = initialGenres,
            ),
            isrc = track.isrc,
            lookupGroups = buildLookupGroups(track, track.isrc),
            isLoading = true,
        )
    }

    suspend fun fetchSongInfo(
        track: TrackItem,
        settings: AppSettings = AppSettings(),
        knownIsrc: String = "",
        forceRefresh: Boolean = false,
        onProgress: ((SongInfoData) -> Unit)? = null,
    ): SongInfoData = withContext(Dispatchers.IO) {
        val keyFlags = "${settings.discogsToken.isNotBlank()}-${settings.lastFmApiKey.isNotBlank()}-${settings.musixmatchApiKey.isNotBlank()}"
        val cacheKey = "${track.cacheKey}::${track.isrc.ifBlank { knownIsrc }.lowercase()}::$keyFlags"
        if (!forceRefresh) {
            memoryCache[cacheKey]?.takeIf { !it.isLoading }?.let { cached ->
                onProgress?.invoke(cached)
                return@withContext cached
            }
        }

        val (initPrimaries, initFeatured) = splitArtists(track.artist, track.title)
        val primaryArtistName = initPrimaries.firstOrNull() ?: track.artist.substringBefore(",").trim()

        // MusicBrainz credits stored separately so MusicBrainz ALWAYS ranks first in every role!
        val mbCredits = linkedMapOf<String, LinkedHashSet<String>>().apply {
            SongCreditsSchema.allCategories.forEach { (_, roles) -> roles.forEach { put(it, linkedSetOf()) } }
        }
        val extraCredits = linkedMapOf<String, LinkedHashSet<String>>().apply {
            SongCreditsSchema.allCategories.forEach { (_, roles) -> roles.forEach { put(it, linkedSetOf()) } }
            initPrimaries.forEach { get("Primary Artist")?.add(it) }
            initFeatured.forEach { get("Featured Artist (feat.)")?.add(it) }
        }

        val mbMatchedFlag = booleanArrayOf(false)
        val sourcesUsed = linkedSetOf<String>()
        val linksByLabel = linkedMapOf<String, ArtistProfileLink>()
        val genres = linkedSetOf<String>().apply {
            if (track.genre.isNotBlank()) add(track.genre.trim())
        }
        val quickSpecs = linkedSetOf<String>()

        var artistType = ""
        var artistOrigin = ""
        var artistActiveSince = ""
        var artistBio = ""
        var artistBioFromWikiOrWeb = false
        var artistImage = ""
        var artistHeroImage = ""
        val galleryUrls = linkedSetOf<String>()
        val artistMembers = linkedMapOf<String, ArtistMember>()
        var deezerArtistId = ""
        var deezerFans = 0L
        var deezerAlbums = 0
        var lastFmListeners = 0L
        var artistTopTracks: List<TrackItem> = emptyList()
        var artistVerified = false
        var songTrivia = ""
        var musicVideoUrl = ""
        var effectiveIsrc = track.isrc.ifBlank { knownIsrc }.trim()
        var discoveredMbRecId = ""
        var discoveredMbArtistId = ""
        var discoveredWikiTitle = ""

        val stateLock = Mutex()

        fun addGalleryUrl(raw: String?) {
            val u = raw?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return
            galleryUrls.add(u)
        }

        fun addMbCredit(role: String, rawName: String?) {
            val clean = rawName?.trim()?.takeIf { it.isNotBlank() } ?: return
            mbCredits[role]?.add(clean)
        }

        fun addExtraCredit(role: String, rawName: String?) {
            val clean = rawName?.trim()?.takeIf { it.isNotBlank() } ?: return
            extraCredits[role]?.add(clean)
        }

        fun addLink(label: String, rawUrl: String?, isSocial: Boolean = true) {
            if (!GLOBAL_CONNECT_LABELS.contains(label)) return
            val url = rawUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return
            val key = label.lowercase()
            // Strictly 1 clean global link per platform
            val existing = linksByLabel[key]
            if (existing != null) {
                val existingLooksGeneric = existing.url.contains("/search") || existing.url.contains("?q=")
                val newLooksDirect = !url.contains("/search") && !url.contains("?q=")
                if (!existingLooksGeneric || !newLooksDirect) return
            }
            linksByLabel[key] = ArtistProfileLink(label = label, url = url, isSocial = isSocial)
        }

        fun buildSnapshot(loading: Boolean): SongInfoData {
            val sections = SongCreditsSchema.allCategories.map { (title, roles) ->
                CreditSection(
                    title = title,
                    entries = roles.map { role ->
                        val merged = linkedMapOf<String, String>()
                        mbCredits[role]?.forEach { name -> merged.putIfAbsent(name.lowercase(), name) }
                        extraCredits[role]?.forEach { name -> merged.putIfAbsent(name.lowercase(), name) }
                        CreditEntry(role = role, names = merged.values.toList())
                    },
                )
            }
            val orderedLinks = linksByLabel.values.sortedWith(
                compareBy<ArtistProfileLink> { !it.isSocial }
                    .thenBy { linkSortRank(it.label) }
                    .thenBy { it.label }
            )
            val orderedSources = buildList {
                if (mbMatchedFlag[0]) add("MusicBrainz (Priority)")
                sourcesUsed.filterNot { it.startsWith("MusicBrainz") }.forEach { add(it) }
            }
            val specs = buildList {
                if (effectiveIsrc.isNotBlank()) add("ISRC: $effectiveIsrc")
                addAll(quickSpecs)
            }
            val dedupGenres = linkedMapOf<String, String>().apply {
                genres.forEach { g ->
                    val trimmed = g.trim()
                    if (trimmed.isNotBlank()) putIfAbsent(trimmed.lowercase(), trimmed)
                }
            }.values.toList().take(8)
            val orderedMembers = artistMembers.values
                .sortedByDescending { it.active }
                .take(20)
            return SongInfoData(
                trackId = track.id,
                sections = sections,
                artistInfo = ArtistInfo(
                    name = primaryArtistName,
                    type = artistType,
                    origin = artistOrigin,
                    activeSince = artistActiveSince,
                    genres = dedupGenres,
                    bio = artistBio,
                    imageUrl = artistImage,
                    heroImageUrl = artistHeroImage.ifBlank { artistImage },
                    galleryUrls = galleryUrls.toList().take(12),
                    mbArtistId = discoveredMbArtistId,
                    deezerArtistId = deezerArtistId,
                    deezerFans = deezerFans,
                    deezerAlbums = deezerAlbums,
                    lastFmListeners = lastFmListeners,
                    topTracks = artistTopTracks,
                    members = orderedMembers,
                    verified = artistVerified,
                    profileLinks = orderedLinks,
                ),
                sourcesUsed = orderedSources,
                isrc = effectiveIsrc,
                quickSpecs = specs.distinct(),
                trivia = songTrivia,
                musicVideoUrl = musicVideoUrl,
                lookupGroups = buildLookupGroups(track, effectiveIsrc),
                isLoading = loading,
            )
        }

        onProgress?.invoke(buildSnapshot(loading = true))

        coroutineScope {
            // Phase 1: Fast zero-key APIs that also reveal ISRC & MusicBrainz IDs
            val deezerJob = async {
                runCatching {
                    val q = enc("${cleanTitle(track.title)} $primaryArtistName")
                    val res = NetworkClient.getString("https://api.deezer.com/search?q=$q&limit=5")
                    if (!res.success || res.body.isBlank()) return@runCatching
                    val arr = JSONObject(res.body).optJSONArray("data") ?: return@runCatching
                    val best = pickBestDeezer(arr, track.title, primaryArtistName) ?: return@runCatching
                    val tid = best.optLong("id", 0L)
                    if (tid <= 0L) return@runCatching

                    val trRes = NetworkClient.getString("https://api.deezer.com/track/$tid")
                    val trObj = if (trRes.success) JSONObject(trRes.body) else null
                    val albId = trObj?.optJSONObject("album")?.optLong("id", 0L)
                        ?: best.optJSONObject("album")?.optLong("id", 0L) ?: 0L
                    val albLabel = if (albId > 0L) {
                        val aRes = NetworkClient.getString("https://api.deezer.com/album/$albId")
                        if (aRes.success) JSONObject(aRes.body).optString("label") else ""
                    } else ""
                    val artObj = trObj?.optJSONObject("artist") ?: best.optJSONObject("artist")
                    val dzArtistIdVal = artObj?.optLong("id", 0L) ?: 0L
                    val dzArtistLink = artObj?.optString("link").orEmpty()
                    var dzArtistPic = artObj?.optString("picture_xl")
                        ?.takeIf { it.isNotBlank() }
                        ?: artObj?.optString("picture_big")
                        ?.takeIf { it.isNotBlank() }
                        ?: artObj?.optString("picture_medium").orEmpty()
                    var dzFans = 0L
                    var dzAlbums = 0
                    val dzTopTracks = mutableListOf<TrackItem>()

                    if (dzArtistIdVal > 0L) {
                        val aInfoRes = NetworkClient.getString("https://api.deezer.com/artist/$dzArtistIdVal")
                        if (aInfoRes.success && aInfoRes.body.isNotBlank()) {
                            val aInfo = JSONObject(aInfoRes.body)
                            dzFans = aInfo.optLong("nb_fan", 0L)
                            dzAlbums = aInfo.optInt("nb_album", 0)
                            aInfo.optString("picture_xl").takeIf { it.startsWith("http") }?.let { dzArtistPic = it }
                            if (dzArtistPic.isBlank()) {
                                aInfo.optString("picture_big").takeIf { it.startsWith("http") }?.let { dzArtistPic = it }
                            }
                        }
                        val topRes = NetworkClient.getString("https://api.deezer.com/artist/$dzArtistIdVal/top?limit=5")
                        if (topRes.success && topRes.body.isNotBlank()) {
                            val tArr = JSONObject(topRes.body).optJSONArray("data")
                            if (tArr != null) {
                                for (i in 0 until tArr.length()) {
                                    val t = tArr.optJSONObject(i) ?: continue
                                    val tTitle = t.optString("title")
                                    if (tTitle.isBlank()) continue
                                    val tAlb = t.optJSONObject("album")
                                    val tArt = t.optJSONObject("artist")?.optString("name").orEmpty().ifBlank { primaryArtistName }
                                    val cover = tAlb?.optString("cover_big")?.takeIf { it.startsWith("http") }
                                        ?: tAlb?.optString("cover_medium").orEmpty()
                                    dzTopTracks.add(
                                        TrackItem(
                                            id = "dz_${t.optLong("id")}",
                                            title = tTitle,
                                            artist = tArt,
                                            album = tAlb?.optString("title").orEmpty(),
                                            artworkUrl = cover,
                                            previewUrl = t.optString("preview"),
                                            durationMs = t.optLong("duration", 0L) * 1000L,
                                            shazamUrl = t.optString("link"),
                                        )
                                    )
                                }
                            }
                        }
                    }

                    val bpm = trObj?.optDouble("bpm", 0.0) ?: 0.0
                    val explicit = trObj?.optBoolean("explicit_lyrics", false) ?: false

                    stateLock.withLock {
                        sourcesUsed.add("Deezer")
                        trObj?.optString("isrc")?.takeIf { it.isNotBlank() }?.let {
                            if (effectiveIsrc.isBlank()) effectiveIsrc = it
                        }
                        if (bpm > 1.0) quickSpecs.add("${bpm.toInt()} BPM")
                        if (explicit) quickSpecs.add("Explicit")
                        val contrib = trObj?.optJSONArray("contributors")
                        if (contrib != null) {
                            for (i in 0 until contrib.length()) {
                                val c = contrib.optJSONObject(i) ?: continue
                                val cName = c.optString("name")
                                val cRole = c.optString("role").lowercase()
                                if (cName.isBlank()) continue
                                if (cRole.contains("feat")) addExtraCredit("Featured Artist (feat.)", cName)
                                else if (cRole.contains("main") || cRole.isBlank()) {
                                    if (cName.equals(primaryArtistName, ignoreCase = true) ||
                                        track.artist.contains(cName, ignoreCase = true)
                                    ) {
                                        addExtraCredit("Primary Artist", cName)
                                    } else {
                                        addExtraCredit("Songwriter / Written By", cName)
                                    }
                                }
                            }
                        }
                        if (albLabel.isNotBlank()) addExtraCredit("Record Label", albLabel)
                        if (dzArtistIdVal > 0L) {
                            deezerArtistId = dzArtistIdVal.toString()
                            artistVerified = true
                        }
                        if (dzFans > 0L) deezerFans = dzFans
                        if (dzAlbums > 0) deezerAlbums = dzAlbums
                        if (dzTopTracks.isNotEmpty()) artistTopTracks = dzTopTracks
                        if (dzArtistLink.isNotBlank()) addLink("Deezer", dzArtistLink, isSocial = false)
                        if (dzArtistPic.isNotBlank()) {
                            if (artistImage.isBlank()) artistImage = dzArtistPic
                            if (artistHeroImage.isBlank()) artistHeroImage = dzArtistPic
                            addGalleryUrl(dzArtistPic)
                        }
                        onProgress?.invoke(buildSnapshot(loading = true))
                    }
                }
            }

            // JioSaavn public API — amazing for Indian/Bollywood & global credits!
            val jioSaavnJob = async {
                runCatching {
                    val q = enc("${cleanTitle(track.title)} $primaryArtistName")
                    val sRes = NetworkClient.getString(
                        "https://www.jiosaavn.com/api.php?__call=search.getResults&q=$q&_format=json&_marker=0&api_version=4&ctx=web6dot0&n=4"
                    )
                    if (!sRes.success || sRes.body.isBlank()) return@runCatching
                    val arr = JSONObject(sRes.body).optJSONArray("results") ?: return@runCatching
                    val best = pickBestJioSaavn(arr, track.title, primaryArtistName) ?: return@runCatching
                    val sid = best.optString("id").takeIf { it.isNotBlank() } ?: return@runCatching
                    val dRes = NetworkClient.getString(
                        "https://www.jiosaavn.com/api.php?__call=song.getDetails&pids=$sid&_format=json&_marker=0&api_version=4&ctx=web6dot0"
                    )
                    val song = if (dRes.success && dRes.body.isNotBlank()) {
                        JSONObject(dRes.body).optJSONArray("songs")?.optJSONObject(0) ?: best
                    } else best
                    val more = song.optJSONObject("more_info")

                    stateLock.withLock {
                        sourcesUsed.add("JioSaavn")
                        song.optString("language").takeIf { it.isNotBlank() }?.let {
                            quickSpecs.add(it.replaceFirstChar { c -> c.uppercase() })
                        }
                        if (more?.optString("320kbps") == "true") quickSpecs.add("320kbps")
                        if (more?.optBoolean("is_dolby_content", false) == true) quickSpecs.add("Dolby Atmos")
                        song.optString("perma_url").takeIf { it.isNotBlank() }?.let {
                            addLink("JioSaavn Song", it, isSocial = false)
                        }
                        more?.optString("music")?.split(",")?.forEach { addExtraCredit("Composer / Music By", it) }
                        more?.optString("label")?.takeIf { it.isNotBlank() }?.let { addExtraCredit("Record Label", it) }
                        more?.optString("copyright_text")?.takeIf { it.isNotBlank() }?.let { cp ->
                            extractLabelFromCopyright(cp)?.let { addExtraCredit("Publisher", it) }
                        }
                        more?.optJSONObject("artistMap")?.let { am ->
                            am.optJSONArray("featured_artists")?.let { fa ->
                                for (i in 0 until fa.length()) {
                                    addExtraCredit("Featured Artist (feat.)", fa.optJSONObject(i)?.optString("name"))
                                }
                            }
                            am.optJSONArray("artists")?.let { allA ->
                                for (i in 0 until allA.length()) {
                                    val ao = allA.optJSONObject(i) ?: continue
                                    val name = ao.optString("name")
                                    val role = ao.optString("role").lowercase()
                                    if (name.isBlank()) continue
                                    when {
                                        role.contains("lyric") -> addExtraCredit("Lyricist / Words By", name)
                                        role.contains("music") -> addExtraCredit("Composer / Music By", name)
                                        role.contains("singer") || role.contains("vocal") -> addExtraCredit("Lead Vocals", name)
                                        role.contains("rap") -> addExtraCredit("Rap / MC", name)
                                    }
                                    if (artistImage.isBlank() && name.equals(primaryArtistName, ignoreCase = true)) {
                                        ao.optString("image").takeIf { it.isNotBlank() }?.let { artistImage = it }
                                    }
                                }
                            }
                        }
                        more?.optJSONObject("trivia")?.optString("text")?.trim()?.takeIf { it.isNotBlank() }?.let {
                            if (songTrivia.isBlank()) songTrivia = it
                        }
                        onProgress?.invoke(buildSnapshot(loading = true))
                    }
                }
            }

            // TheAudioDB (free key 123) — gives exact MusicBrainz IDs + YouTube MV + bio + label + socials!
            val audioDbJob = async {
                runCatching {
                    val tRes = NetworkClient.getString(
                        "https://www.theaudiodb.com/api/v1/json/123/searchtrack.php?s=${enc(primaryArtistName)}&t=${enc(cleanTitle(track.title))}"
                    )
                    val tObj = if (tRes.success && tRes.body.isNotBlank()) {
                        JSONObject(tRes.body).optJSONArray("track")?.optJSONObject(0)
                    } else null
                    val aRes = NetworkClient.getString(
                        "https://www.theaudiodb.com/api/v1/json/123/search.php?s=${enc(primaryArtistName)}"
                    )
                    val aObj = if (aRes.success && aRes.body.isNotBlank()) {
                        JSONObject(aRes.body).optJSONArray("artists")?.optJSONObject(0)
                    } else null
                    if (tObj == null && aObj == null) return@runCatching

                    stateLock.withLock {
                        sourcesUsed.add("TheAudioDB")
                        tObj?.let { t ->
                            t.optString("strMusicBrainzID").takeIf { it.isNotBlank() && it != "null" }?.let {
                                if (discoveredMbRecId.isBlank()) discoveredMbRecId = it
                            }
                            t.optString("strMusicBrainzArtistID").takeIf { it.isNotBlank() && it != "null" }?.let {
                                if (discoveredMbArtistId.isBlank()) discoveredMbArtistId = it
                            }
                            t.optString("strGenre").takeIf { it.isNotBlank() && it != "null" }?.let { genres.add(it) }
                            t.optString("strMood").takeIf { it.isNotBlank() && it != "null" }?.let { quickSpecs.add("Mood: $it") }
                            t.optString("strMusicVid").takeIf { it.startsWith("http") }?.let {
                                musicVideoUrl = it
                                addLink("YouTube MV", it, isSocial = false)
                            }
                        }
                        aObj?.let { a ->
                            val adbMbId = a.optString("strMusicBrainzID").trim().takeIf { it.isNotBlank() && it != "null" }.orEmpty()
                            val adbNameNorm = normalize(a.optString("strArtist"))
                            val targetNorm = normalize(primaryArtistName)
                            val mbMismatch = discoveredMbArtistId.isNotBlank() && adbMbId.isNotBlank() &&
                                !adbMbId.equals(discoveredMbArtistId, ignoreCase = true)
                            val unverifiedShortName = targetNorm.length <= 3 && adbMbId.isBlank()
                            if (mbMismatch || unverifiedShortName || adbNameNorm != targetNorm) {
                                return@let
                            }
                            artistVerified = true
                            if (adbMbId.isNotBlank() && discoveredMbArtistId.isBlank()) discoveredMbArtistId = adbMbId
                            a.optString("strLabel").takeIf { it.isNotBlank() && it != "null" }?.let {
                                addExtraCredit("Record Label", it)
                            }
                            a.optString("strCountry").takeIf { it.isNotBlank() && it != "null" && adbMbId.isNotBlank() }?.let {
                                if (artistOrigin.isBlank()) artistOrigin = it
                            }
                            a.optString("intFormedYear").takeIf { it.isNotBlank() && it != "0" && it != "null" }?.let {
                                if (artistActiveSince.isBlank()) artistActiveSince = "Since $it"
                            }
                            a.optString("strGenre").takeIf { it.isNotBlank() && it != "null" }?.let { genres.add(it) }
                            a.optString("strStyle").takeIf { it.isNotBlank() && it != "null" }?.let { genres.add(it) }
                            a.optString("strBiographyEN").takeIf { it.isNotBlank() && it != "null" }?.let {
                                if (!artistBioFromWikiOrWeb && artistBio.isBlank()) artistBio = it.trim()
                            }
                            val thumb = a.optString("strArtistThumb").takeIf { isValidArtistPhotoUrl(it) }
                            val fanart = a.optString("strArtistFanart").takeIf { isValidArtistPhotoUrl(it) }
                            val wideThumb = a.optString("strArtistWideThumb").takeIf { isValidArtistPhotoUrl(it) }
                            val banner = a.optString("strArtistBanner").takeIf { isValidArtistPhotoUrl(it) }
                            val fanart2 = a.optString("strArtistFanart2").takeIf { isValidArtistPhotoUrl(it) }
                            val fanart3 = a.optString("strArtistFanart3").takeIf { isValidArtistPhotoUrl(it) }
                            val fanart4 = a.optString("strArtistFanart4").takeIf { isValidArtistPhotoUrl(it) }
                            val clearart = a.optString("strArtistClearart").takeIf { isValidArtistPhotoUrl(it) }
                            if (thumb != null && artistImage.isBlank()) artistImage = thumb
                            val preferredHero = fanart ?: wideThumb ?: thumb ?: fanart2
                            if (preferredHero != null && artistHeroImage.isBlank()) artistHeroImage = preferredHero
                            listOfNotNull(fanart, fanart2, fanart3, fanart4, wideThumb, banner, thumb, clearart)
                                .forEach { addGalleryUrl(it) }
                            normalizeWebsiteUrl(a.optString("strWebsite"))?.let { addLink("Official Website", it, isSocial = true) }
                            normalizeSocialUrl(a.optString("strFacebook"), "https://www.facebook.com/")?.let { addLink("Facebook", it, isSocial = true) }
                            normalizeSocialUrl(a.optString("strTwitter"), "https://x.com/")?.let { addLink("X (Twitter)", it, isSocial = true) }
                        }
                        onProgress?.invoke(buildSnapshot(loading = true))
                    }
                }
            }

            // Lyrics Databases metadata (LyricsPlus songWriters + ISRC + language + lrc.red TTML <songwriters>)
            val lyricsDbJob = async {
                runCatching {
                    val lpRes = NetworkClient.getString(
                        "https://lyricsplus.binimum.org/v2/lyrics/get?title=${enc(cleanTitle(track.title))}&artist=${enc(primaryArtistName)}"
                    )
                    if (lpRes.success && lpRes.body.startsWith("{")) {
                        val meta = JSONObject(lpRes.body).optJSONObject("metadata")
                        if (meta != null) {
                            stateLock.withLock {
                                sourcesUsed.add("LyricsDB (Apple/lrc.red)")
                                meta.optJSONArray("songWriters")?.let { sw ->
                                    for (i in 0 until sw.length()) addExtraCredit("Songwriter / Written By", sw.optString(i))
                                }
                                meta.optString("language").takeIf { it.isNotBlank() && it != "null" }?.let {
                                    quickSpecs.add("Lang: ${it.uppercase()}")
                                }
                                val srcUrl = meta.optString("sourceUrl")
                                val isrcMatch = Regex("""/s/([A-Z0-9]{12})""", RegexOption.IGNORE_CASE).find(srcUrl)
                                if (isrcMatch != null && effectiveIsrc.isBlank()) {
                                    effectiveIsrc = isrcMatch.groupValues[1].uppercase()
                                }
                                onProgress?.invoke(buildSnapshot(loading = true))
                            }
                        }
                    }
                    // Also check lrc.red TTML directly for <songwriters> if we have an ISRC
                    val isrcNow = stateLock.withLock { effectiveIsrc }
                    if (isrcNow.isNotBlank()) {
                        val ttmlRes = NetworkClient.getString("https://lrc.red/s/${enc(isrcNow)}.ttml")
                        if (ttmlRes.success && ttmlRes.body.contains("<songwriter")) {
                            val swMatches = Regex("""<songwriter[^>]*>([^<]+)</songwriter>""", RegexOption.IGNORE_CASE)
                                .findAll(ttmlRes.body).map { it.groupValues[1].trim() }.filter { it.isNotBlank() }.toList()
                            if (swMatches.isNotEmpty()) {
                                stateLock.withLock {
                                    sourcesUsed.add("LyricsDB (lrc.red)")
                                    swMatches.forEach { addExtraCredit("Songwriter / Written By", it) }
                                    onProgress?.invoke(buildSnapshot(loading = true))
                                }
                            }
                        }
                    }
                }
            }

            // Apple iTunes Lookup API (copyright/label/publisher + Apple Music artist link)
            val itunesJob = async {
                runCatching {
                    val q = enc("${cleanTitle(track.title)} $primaryArtistName")
                    val res = NetworkClient.getString("https://itunes.apple.com/search?term=$q&entity=song&limit=5")
                    if (!res.success || res.body.isBlank()) return@runCatching
                    val arr = JSONObject(res.body).optJSONArray("results") ?: return@runCatching
                    val best = pickBestItunes(arr, track.title, primaryArtistName) ?: return@runCatching
                    val colId = best.optLong("collectionId", 0L)
                    val artId = best.optLong("artistId", 0L)
                    val genre = best.optString("primaryGenreName")
                    var copyright = ""
                    var artistUrl = ""

                    if (colId > 0L) {
                        val colRes = NetworkClient.getString("https://itunes.apple.com/lookup?id=$colId&entity=album")
                        if (colRes.success) {
                            copyright = JSONObject(colRes.body).optJSONArray("results")?.optJSONObject(0)?.optString("copyright").orEmpty()
                        }
                    }
                    if (artId > 0L) {
                        val alRes = NetworkClient.getString("https://itunes.apple.com/lookup?id=$artId")
                        if (alRes.success) {
                            artistUrl = JSONObject(alRes.body).optJSONArray("results")?.optJSONObject(0)?.optString("artistLinkUrl").orEmpty()
                        }
                    }

                    stateLock.withLock {
                        sourcesUsed.add("Apple Music")
                        if (genre.isNotBlank()) genres.add(genre)
                        extractLabelFromCopyright(copyright)?.let { addExtraCredit("Record Label", it) }
                        if (copyright.contains("©")) {
                            extractPublisherFromCopyright(copyright)?.let { addExtraCredit("Publisher", it) }
                        }
                        if (artistUrl.isNotBlank()) addLink("Apple Music", artistUrl, isSocial = false)
                        onProgress?.invoke(buildSnapshot(loading = true))
                    }
                }
            }

            // Wikidata API (verified social media handles, MB Artist ID, Wikipedia page title)
            val wikidataJob = async {
                runCatching {
                    val q = enc(primaryArtistName)
                    val sRes = NetworkClient.getString(
                        "https://www.wikidata.org/w/api.php?action=wbsearchentities&search=$q&language=en&format=json&limit=5"
                    )
                    if (!sRes.success || sRes.body.isBlank()) return@runCatching
                    val arr = JSONObject(sRes.body).optJSONArray("search") ?: return@runCatching
                    val best = pickBestWikidataEntity(arr, primaryArtistName) ?: return@runCatching
                    val qid = best.optString("id").takeIf { it.isNotBlank() } ?: return@runCatching

                    val eRes = NetworkClient.getString(
                        "https://www.wikidata.org/w/api.php?action=wbgetentities&ids=$qid&props=claims|descriptions|sitelinks&format=json"
                    )
                    if (!eRes.success || eRes.body.isBlank()) return@runCatching
                    val entity = JSONObject(eRes.body).optJSONObject("entities")?.optJSONObject(qid) ?: return@runCatching
                    val claims = entity.optJSONObject("claims")
                    val sitelinks = entity.optJSONObject("sitelinks")
                    val wikiTitle = sitelinks?.optJSONObject("enwiki")?.optString("title").orEmpty()
                    val desc = entity.optJSONObject("descriptions")?.optJSONObject("en")?.optString("value").orEmpty()

                    fun claimStr(prop: String): String {
                        val cArr = claims?.optJSONArray(prop) ?: return ""
                        val dv = cArr.optJSONObject(0)?.optJSONObject("mainsnak")?.optJSONObject("datavalue") ?: return ""
                        val v = dv.opt("value") ?: return ""
                        return when (v) {
                            is String -> v
                            is JSONObject -> v.optString("time").removePrefix("+").take(10)
                            else -> ""
                        }
                    }

                    stateLock.withLock {
                        sourcesUsed.add("Wikidata")
                        addLink("Wikidata", "https://www.wikidata.org/wiki/$qid", isSocial = false)
                        if (wikiTitle.isNotBlank()) {
                            discoveredWikiTitle = wikiTitle
                            addLink("Wikipedia", "https://en.wikipedia.org/wiki/${enc(wikiTitle.replace(' ', '_'))}", isSocial = false)
                        }
                        if (artistBio.isBlank() && desc.isNotBlank()) artistBio = desc.replaceFirstChar { it.uppercase() }
                        claimStr("P569").takeIf { it.isNotBlank() }?.let { if (artistActiveSince.isBlank()) artistActiveSince = "Born ${it.take(4)}" }
                        claimStr("P571").takeIf { it.isNotBlank() }?.let { if (artistActiveSince.isBlank()) artistActiveSince = "Since ${it.take(4)}" }
                        claimStr("P434").takeIf { it.isNotBlank() }?.let {
                            if (discoveredMbArtistId.isBlank()) discoveredMbArtistId = it
                            addLink("MusicBrainz", "https://musicbrainz.org/artist/$it", isSocial = false)
                        }
                        claimStr("P856").takeIf { it.isNotBlank() }?.let { addLink("Official Website", it, isSocial = true) }
                        claimStr("P2003").takeIf { it.isNotBlank() }?.let { addLink("Instagram", "https://www.instagram.com/${it.removePrefix("@")}", isSocial = true) }
                        claimStr("P2002").takeIf { it.isNotBlank() }?.let { addLink("X (Twitter)", "https://x.com/${it.removePrefix("@")}", isSocial = true) }
                        claimStr("P2397").takeIf { it.isNotBlank() }?.let { addLink("YouTube", "https://www.youtube.com/channel/$it", isSocial = true) }
                        claimStr("P2013").takeIf { it.isNotBlank() }?.let { addLink("Facebook", "https://www.facebook.com/$it", isSocial = true) }
                        claimStr("P7085").takeIf { it.isNotBlank() }?.let { addLink("TikTok", "https://www.tiktok.com/@${it.removePrefix("@")}", isSocial = true) }
                        claimStr("P11892").takeIf { it.isNotBlank() }?.let { addLink("Threads", "https://www.threads.net/@${it.removePrefix("@")}", isSocial = true) }
                        claimStr("P3040").takeIf { it.isNotBlank() }?.let { addLink("SoundCloud", "https://soundcloud.com/$it", isSocial = true) }
                        claimStr("P3283").takeIf { it.isNotBlank() }?.let { addLink("Bandcamp", "https://$it.bandcamp.com", isSocial = true) }
                        claimStr("P1902").takeIf { it.isNotBlank() }?.let { addLink("Spotify", "https://open.spotify.com/artist/$it", isSocial = false) }
                        claimStr("P2850").takeIf { it.isNotBlank() }?.let { addLink("Apple Music", "https://music.apple.com/artist/$it", isSocial = false) }
                        claimStr("P2722").takeIf { it.isNotBlank() }?.let { addLink("Deezer", "https://www.deezer.com/artist/$it", isSocial = false) }
                        claimStr("P4576").takeIf { it.isNotBlank() }?.let { addLink("Tidal", "https://tidal.com/artist/$it", isSocial = false) }
                        claimStr("P2373").takeIf { it.isNotBlank() }?.let { addLink("Genius", "https://genius.com/artists/$it", isSocial = false) }
                        claimStr("P1953").takeIf { it.isNotBlank() }?.let { addLink("Discogs", "https://www.discogs.com/artist/$it", isSocial = false) }
                        claimStr("P345").takeIf { it.isNotBlank() }?.let { addLink("IMDb", "https://www.imdb.com/name/$it", isSocial = false) }
                        claimStr("P3192").takeIf { it.isNotBlank() }?.let { addLink("Last.fm", "https://www.last.fm/music/$it", isSocial = false) }
                        claimStr("P1728").takeIf { it.isNotBlank() }?.let { addLink("AllMusic", "https://www.allmusic.com/artist/$it", isSocial = false) }
                        onProgress?.invoke(buildSnapshot(loading = true))
                    }
                }
            }

            deezerJob.await()
            jioSaavnJob.await()
            audioDbJob.await()
            lyricsDbJob.await()
            itunesJob.await()
            wikidataJob.await()

            // Phase 2: PRIORITY #1 — MusicBrainz WS/2 (recording + work + up to 2 releases + artist!)
            val mbJob = async {
                runCatching {
                    val recId = discoveredMbRecId.ifBlank {
                        findMbRecordingId(effectiveIsrc, cleanTitle(track.title), primaryArtistName).orEmpty()
                    }
                    if (recId.isNotBlank()) {
                        val rec = mbGetJson(
                            "https://musicbrainz.org/ws/2/recording/$recId?inc=artist-credits+artist-rels+work-rels+label-rels+releases+genres+tags+url-rels+annotation&fmt=json"
                        )
                        if (rec != null) {
                            var workId: String? = null
                            val releaseIds = mutableListOf<String>()

                            stateLock.withLock {
                                mbMatchedFlag[0] = true
                                val ac = rec.optJSONArray("artist-credit")
                                if (ac != null) {
                                    for (i in 0 until ac.length()) {
                                        val ao = ac.optJSONObject(i) ?: continue
                                        val artObj = ao.optJSONObject("artist") ?: continue
                                        val aName = artObj.optString("name")
                                        val prevJoin = if (i > 0) ac.optJSONObject(i - 1)?.optString("joinphrase")?.lowercase().orEmpty() else ""
                                        if (discoveredMbArtistId.isBlank()) discoveredMbArtistId = artObj.optString("id")
                                        if (i > 0 && prevJoin.contains("feat")) addMbCredit("Featured Artist (feat.)", aName)
                                        else addMbCredit("Primary Artist", aName)
                                    }
                                }
                                rec.optJSONArray("genres")?.let { gArr ->
                                    for (i in 0 until minOf(gArr.length(), 4)) {
                                        gArr.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }?.let {
                                            genres.add(it.replaceFirstChar { c -> c.uppercase() })
                                        }
                                    }
                                }
                                parseMbRelations(rec.optJSONArray("relations"), ::addMbCredit, ::addLink) { wId ->
                                    if (workId == null) workId = wId
                                }
                                rec.optJSONArray("releases")?.let { relArr ->
                                    for (i in 0 until minOf(relArr.length(), 2)) {
                                        relArr.optJSONObject(i)?.optString("id")?.takeIf { it.isNotBlank() }?.let { releaseIds.add(it) }
                                    }
                                }
                                onProgress?.invoke(buildSnapshot(loading = true))
                            }

                            workId?.let { wid ->
                                val wk = mbGetJson("https://musicbrainz.org/ws/2/work/$wid?inc=artist-rels+label-rels+url-rels+annotation&fmt=json")
                                if (wk != null) {
                                    stateLock.withLock {
                                        mbMatchedFlag[0] = true
                                        parseMbRelations(wk.optJSONArray("relations"), ::addMbCredit, ::addLink) {}
                                        onProgress?.invoke(buildSnapshot(loading = true))
                                    }
                                }
                            }

                            releaseIds.forEach { relId ->
                                val rel = mbGetJson("https://musicbrainz.org/ws/2/release/$relId?inc=labels+artist-rels+label-rels+url-rels+annotation&fmt=json")
                                if (rel != null) {
                                    stateLock.withLock {
                                        mbMatchedFlag[0] = true
                                        rel.optJSONArray("label-info")?.let { liArr ->
                                            for (i in 0 until liArr.length()) {
                                                val lbl = liArr.optJSONObject(i)?.optJSONObject("label")?.optString("name")
                                                if (!lbl.isNullOrBlank()) addMbCredit("Record Label", lbl)
                                            }
                                        }
                                        parseMbRelations(rel.optJSONArray("relations"), ::addMbCredit, ::addLink) {}
                                        onProgress?.invoke(buildSnapshot(loading = true))
                                    }
                                }
                            }
                        }
                    }

                    val aid = discoveredMbArtistId.ifBlank { findMbArtistId(primaryArtistName).orEmpty() }
                    if (aid.isNotBlank()) {
                        val art = mbGetJson("https://musicbrainz.org/ws/2/artist/$aid?inc=url-rels+artist-rels+genres+tags+annotation&fmt=json")
                        if (art != null) {
                            val parsedMembers = mutableListOf<ArtistMember>()
                            stateLock.withLock {
                                mbMatchedFlag[0] = true
                                artistVerified = true
                                if (artistType.isBlank()) artistType = art.optString("type")
                                if (artistOrigin.isBlank()) {
                                    val areaName = art.optJSONObject("area")?.optString("name").orEmpty()
                                    val beginArea = art.optJSONObject("begin-area")?.optString("name").orEmpty()
                                    val country = art.optString("country")
                                    artistOrigin = listOf(beginArea, areaName).filter { it.isNotBlank() }.distinct().joinToString(", ")
                                        .ifBlank { country }
                                }
                                art.optJSONObject("life-span")?.let { ls ->
                                    val begin = ls.optString("begin").take(4)
                                    val end = ls.optString("end").take(4)
                                    if (begin.isNotBlank() && artistActiveSince.isBlank()) {
                                        val prefix = if (art.optString("type").equals("Group", ignoreCase = true)) "Formed" else "Active / Born"
                                        artistActiveSince = if (end.isNotBlank()) "$begin–$end" else "$prefix $begin"
                                    }
                                }
                                art.optJSONArray("genres")?.let { gArr ->
                                    for (i in 0 until minOf(gArr.length(), 5)) {
                                        gArr.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }?.let {
                                            genres.add(it.replaceFirstChar { c -> c.uppercase() })
                                        }
                                    }
                                }
                                art.optJSONArray("relations")?.let { rels ->
                                    for (i in 0 until rels.length()) {
                                        val r = rels.optJSONObject(i) ?: continue
                                        when (r.optString("target-type")) {
                                            "url" -> {
                                                val url = r.optJSONObject("url")?.optString("resource").orEmpty()
                                                if (url.isNotBlank()) {
                                                    classifyUrlLink(r.optString("type"), url)?.let { (lbl, isSoc) ->
                                                        addLink(lbl, url, isSocial = isSoc)
                                                    }
                                                }
                                            }
                                            "artist" -> {
                                                val parentType = art.optString("type").lowercase()
                                                val isGroupParent = parentType == "group" || parentType == "choir" || parentType == "orchestra"
                                                val relType = r.optString("type").lowercase()
                                                val direction = r.optString("direction").lowercase()
                                                if (isGroupParent && relType == "member of band" && direction == "backward") {
                                                    val mObj = r.optJSONObject("artist") ?: continue
                                                    val targetType = mObj.optString("type").lowercase()
                                                    if (targetType == "group" || targetType == "choir" || targetType == "orchestra") continue
                                                    val mName = mObj.optString("name")
                                                        .replace('\u2010', '-')
                                                        .replace('\u2011', '-')
                                                        .replace('\u2013', '-')
                                                        .trim()
                                                    val mId = mObj.optString("id").trim()
                                                    if (mName.isBlank()) continue
                                                    val ended = r.optBoolean("ended", false)
                                                    val attrs = buildList {
                                                        r.optJSONArray("attributes")?.let { aa ->
                                                            for (j in 0 until aa.length()) {
                                                                val a = aa.optString(j).trim()
                                                                if (a.isNotBlank() &&
                                                                    !a.equals("original", ignoreCase = true) &&
                                                                    !a.equals("founder", ignoreCase = true) &&
                                                                    !a.equals("past", ignoreCase = true) &&
                                                                    !a.equals("minor", ignoreCase = true)
                                                                ) {
                                                                    add(a.replaceFirstChar { c -> c.uppercase() })
                                                                }
                                                            }
                                                        }
                                                    }
                                                    val roleStr = attrs.distinct().take(2).joinToString(", ")
                                                    val mKey = mName.lowercase()
                                                    val existing = artistMembers[mKey]
                                                    if (existing == null || (!ended && !existing.active)) {
                                                        artistMembers[mKey] = ArtistMember(
                                                            name = mName,
                                                            mbArtistId = mId,
                                                            role = roleStr,
                                                            active = !ended,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    parsedMembers.addAll(artistMembers.values)
                                }
                                onProgress?.invoke(buildSnapshot(loading = true))
                            }

                            // Batch-fetch member portraits from Wikipedia in one request!
                            if (parsedMembers.isNotEmpty()) {
                                val thumbs = fetchMemberThumbnailsBatch(parsedMembers.map { it.name })
                                if (thumbs.isNotEmpty()) {
                                    stateLock.withLock {
                                        thumbs.forEach { (key, imgUrl) ->
                                            artistMembers[key]?.let { existing ->
                                                artistMembers[key] = existing.copy(imageUrl = imgUrl)
                                            }
                                        }
                                        onProgress?.invoke(buildSnapshot(loading = true))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Phase 2b: Wikipedia Song Infobox + Artist Bio & External Links (run in parallel so Artist ABOUT loads fast!)
            val wikiJob = async {
                coroutineScope {
                    val songWikiJob = async {
                        runCatching {
                            val songQ = enc("${cleanTitle(track.title)} song $primaryArtistName")
                            val wsRes = NetworkClient.getString(
                                "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$songQ&format=json&srlimit=3"
                            )
                            if (wsRes.success && wsRes.body.isNotBlank()) {
                                val hits = JSONObject(wsRes.body).optJSONObject("query")?.optJSONArray("search")
                                val normTitle = normalize(cleanTitle(track.title))
                                var matchedPageTitle = ""
                                if (hits != null) {
                                    for (i in 0 until hits.length()) {
                                        val ht = hits.optJSONObject(i)?.optString("title").orEmpty()
                                        if (normalize(ht).contains(normTitle)) {
                                            matchedPageTitle = ht
                                            break
                                        }
                                    }
                                }
                                if (matchedPageTitle.isNotBlank()) {
                                    val wtRes = NetworkClient.getString(
                                        "https://en.wikipedia.org/w/api.php?action=query&prop=revisions&rvprop=content&rvslots=main&rvsection=0&titles=${enc(matchedPageTitle.replace(' ', '_'))}&format=json"
                                    )
                                    if (wtRes.success && wtRes.body.isNotBlank()) {
                                        val pages = JSONObject(wtRes.body).optJSONObject("query")?.optJSONObject("pages")
                                        val firstKey = pages?.keys()?.asSequence()?.firstOrNull()
                                        val content = firstKey?.let {
                                            pages.optJSONObject(it)?.optJSONArray("revisions")
                                                ?.optJSONObject(0)?.optJSONObject("slots")
                                                ?.optJSONObject("main")?.optString("*")
                                        }.orEmpty()
                                        val parsedCredits = parseWikipediaInfoboxCredits(content)
                                        if (parsedCredits.isNotEmpty()) {
                                            stateLock.withLock {
                                                sourcesUsed.add("Wikipedia")
                                                parsedCredits.forEach { (role, names) -> names.forEach { addExtraCredit(role, it) } }
                                                onProgress?.invoke(buildSnapshot(loading = true))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                runCatching {
                    val musicKeywords = listOf("singer", "musician", "band", "composer", "rapper", "songwriter", "producer", "dj", "duo", "group", "music", "vocalist", "artist", "guitarist", "pianist")

                    fun fetchWikiSummary(pageTitle: String): JSONObject? {
                        val encPage = enc(pageTitle.replace(' ', '_'))
                        val res = NetworkClient.getString("https://en.wikipedia.org/api/rest_v1/page/summary/$encPage")
                        if (!res.success || res.body.isBlank()) return null
                        val obj = runCatching { JSONObject(res.body) }.getOrNull() ?: return null
                        if (obj.optString("type").equals("disambiguation", ignoreCase = true)) return null
                        return obj.takeIf { it.optString("extract").isNotBlank() }
                    }

                    val initialTitle = discoveredWikiTitle.ifBlank { primaryArtistName }
                    var w = fetchWikiSummary(initialTitle)
                    var resolvedTitle = initialTitle

                    val initialValid = w != null && (
                        discoveredWikiTitle.isNotBlank() ||
                            musicKeywords.any {
                                "${w.optString("description")} ${w.optString("extract")}".lowercase().contains(it)
                            }
                        )

                    // Fallback: search Wikipedia explicitly if direct title missed or hit wrong topic!
                    if (!initialValid) {
                        w = null
                        val artistSearchQ = enc("$primaryArtistName singer musician composer band")
                        val asRes = NetworkClient.getString(
                            "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$artistSearchQ&format=json&srlimit=5"
                        )
                        if (asRes.success && asRes.body.isNotBlank()) {
                            val hits = runCatching { JSONObject(asRes.body) }.getOrNull()
                                ?.optJSONObject("query")?.optJSONArray("search")
                            val normArtist = normalize(primaryArtistName)
                            if (hits != null) {
                                for (i in 0 until hits.length()) {
                                    val hit = hits.optJSONObject(i) ?: continue
                                    val ht = hit.optString("title")
                                    val snippet = hit.optString("snippet").lowercase()
                                    if (normalize(ht).contains(normArtist) && musicKeywords.any { snippet.contains(it) }) {
                                        val cand = fetchWikiSummary(ht)
                                        if (cand != null) {
                                            w = cand
                                            resolvedTitle = ht
                                            break
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (w != null) {
                        val extract = w.optString("extract").trim()
                        val thumb = w.optJSONObject("thumbnail")?.optString("source").orEmpty()
                        val origImg = w.optJSONObject("originalimage")?.optString("source").orEmpty()
                        val pageUrl = w.optJSONObject("content_urls")?.optJSONObject("desktop")?.optString("page").orEmpty()
                        stateLock.withLock {
                            sourcesUsed.add("Wikipedia")
                            artistVerified = true
                            artistBio = extract
                            artistBioFromWikiOrWeb = true
                            val bestWikiImg = origImg.ifBlank { thumb }
                            if (bestWikiImg.isNotBlank()) {
                                if (artistImage.isBlank()) artistImage = thumb.ifBlank { origImg }
                                if (artistHeroImage.isBlank()) artistHeroImage = bestWikiImg
                                addGalleryUrl(bestWikiImg)
                            }
                            if (pageUrl.isNotBlank()) addLink("Wikipedia", pageUrl, isSocial = false)
                            onProgress?.invoke(buildSnapshot(loading = true))
                        }
                        val encT = enc(resolvedTitle.replace(' ', '_'))
                        val extRes = NetworkClient.getString(
                            "https://en.wikipedia.org/w/api.php?action=query&titles=$encT&prop=extlinks&ellimit=500&format=json"
                        )
                        if (extRes.success && extRes.body.isNotBlank()) {
                            val pages = JSONObject(extRes.body).optJSONObject("query")?.optJSONObject("pages")
                            val firstKey = pages?.keys()?.asSequence()?.firstOrNull()
                            val extArr = firstKey?.let { pages.optJSONObject(it)?.optJSONArray("extlinks") }
                            if (extArr != null) {
                                stateLock.withLock {
                                    for (i in 0 until extArr.length()) {
                                        val eo = extArr.optJSONObject(i) ?: continue
                                        val rawUrl = eo.optString("url").ifBlank { eo.optString("*") }
                                        if (rawUrl.isBlank()) continue
                                        classifyUrlLink("", rawUrl)?.let { (lbl, isSoc) ->
                                            if (isSoc || lbl in listOf("Spotify", "Apple Music", "IMDb", "Discogs", "Genius", "AllMusic")) {
                                                addLink(lbl, rawUrl, isSocial = isSoc)
                                            }
                                        }
                                    }
                                    onProgress?.invoke(buildSnapshot(loading = true))
                                }
                            }
                        }
                    } else {
                        // Web Search fallback (DuckDuckGo Instant Answer API — free, zero key)
                        val ddgRes = NetworkClient.getString(
                            "https://api.duckduckgo.com/?q=${enc("$primaryArtistName musician singer")}&format=json&no_html=1&skip_disambig=1"
                        )
                        if (ddgRes.success && ddgRes.body.isNotBlank()) {
                            val ddg = runCatching { JSONObject(ddgRes.body) }.getOrNull()
                            val absText = ddg?.optString("AbstractText")?.trim().orEmpty()
                            val absUrl = ddg?.optString("AbstractURL")?.trim().orEmpty()
                            if (absText.length >= 40) {
                                stateLock.withLock {
                                    sourcesUsed.add("Web Search")
                                    if (!artistBioFromWikiOrWeb) {
                                        artistBio = absText
                                        artistBioFromWikiOrWeb = true
                                    }
                                    if (absUrl.contains("wikipedia.org")) addLink("Wikipedia", absUrl, isSocial = false)
                                    onProgress?.invoke(buildSnapshot(loading = true))
                                }
                            }
                        }
                    }
                }
                    songWikiJob.await()
                }
            }

            // Phase 2c: Genius Public API (best-effort on mobile IP — full custom_performances + social handles)
            val geniusJob = async {
                runCatching {
                    val q = enc("${cleanTitle(track.title)} $primaryArtistName")
                    val sRes = NetworkClient.getString("https://api.genius.com/search?q=$q")
                    if (!sRes.success || sRes.body.isBlank()) return@runCatching
                    val hits = JSONObject(sRes.body).optJSONObject("response")?.optJSONArray("hits") ?: return@runCatching
                    var songId = 0L
                    for (i in 0 until hits.length()) {
                        val resObj = hits.optJSONObject(i)?.optJSONObject("result") ?: continue
                        val ht = normalize(resObj.optString("title"))
                        val ha = normalize(resObj.optJSONObject("primary_artist")?.optString("name").orEmpty())
                        if ((ht.contains(normalize(cleanTitle(track.title))) || normalize(cleanTitle(track.title)).contains(ht)) &&
                            (ha.contains(normalize(primaryArtistName)) || normalize(primaryArtistName).contains(ha))
                        ) {
                            songId = resObj.optLong("id", 0L)
                            break
                        }
                    }
                    if (songId <= 0L) return@runCatching
                    val dRes = NetworkClient.getString("https://api.genius.com/songs/$songId")
                    if (!dRes.success || dRes.body.isBlank()) return@runCatching
                    val song = JSONObject(dRes.body).optJSONObject("response")?.optJSONObject("song") ?: return@runCatching

                    stateLock.withLock {
                        sourcesUsed.add("Genius")
                        fun addArtistArr(arr: JSONArray?, role: String) {
                            if (arr == null) return
                            for (i in 0 until arr.length()) addExtraCredit(role, arr.optJSONObject(i)?.optString("name"))
                        }
                        addArtistArr(song.optJSONArray("writer_artists"), "Songwriter / Written By")
                        addArtistArr(song.optJSONArray("producer_artists"), "Record Producer")
                        addArtistArr(song.optJSONArray("featured_artists"), "Featured Artist (feat.)")
                        song.optJSONObject("primary_artist")?.let { pa ->
                            addExtraCredit("Primary Artist", pa.optString("name"))
                            pa.optString("url").takeIf { it.isNotBlank() }?.let { addLink("Genius", it, isSocial = false) }
                            pa.optString("instagram_name").takeIf { it.isNotBlank() && it != "null" }?.let {
                                addLink("Instagram", "https://www.instagram.com/${it.removePrefix("@")}", isSocial = true)
                            }
                            pa.optString("twitter_name").takeIf { it.isNotBlank() && it != "null" }?.let {
                                addLink("X (Twitter)", "https://x.com/${it.removePrefix("@")}", isSocial = true)
                            }
                            pa.optString("facebook_name").takeIf { it.isNotBlank() && it != "null" }?.let {
                                addLink("Facebook", "https://www.facebook.com/$it", isSocial = true)
                            }
                            if (artistImage.isBlank()) {
                                pa.optString("image_url").takeIf { it.isNotBlank() && !it.contains("default_avatar") }?.let { artistImage = it }
                            }
                        }
                        val cp = song.optJSONArray("custom_performances")
                        if (cp != null) {
                            for (i in 0 until cp.length()) {
                                val entry = cp.optJSONObject(i) ?: continue
                                val mappedRoles = mapExternalRoleToSchema(entry.optString("label"))
                                val artists = entry.optJSONArray("artists") ?: continue
                                for (j in 0 until artists.length()) {
                                    val name = artists.optJSONObject(j)?.optString("name")
                                    mappedRoles.forEach { r -> addExtraCredit(r, name) }
                                }
                            }
                        }
                        song.optJSONObject("album")?.optString("label")?.takeIf { it.isNotBlank() }?.let {
                            addExtraCredit("Record Label", it)
                        }
                        onProgress?.invoke(buildSnapshot(loading = true))
                    }
                }
            }

            // Phase 3: Optional Token-Based Developer APIs (Discogs / Last.fm / Musixmatch)
            val discogsJob = async {
                val token = settings.discogsToken.trim()
                if (token.isBlank()) return@async
                runCatching {
                    val headers = mapOf("Authorization" to "Discogs token=$token", "User-Agent" to MB_USER_AGENT)
                    val sRes = NetworkClient.getString(
                        "https://api.discogs.com/database/search?q=${enc("${cleanTitle(track.title)} $primaryArtistName")}&type=release&per_page=3",
                        headers = headers,
                    )
                    if (!sRes.success || sRes.body.isBlank()) return@runCatching
                    val relId = JSONObject(sRes.body).optJSONArray("results")?.optJSONObject(0)?.optLong("id", 0L) ?: 0L
                    if (relId <= 0L) return@runCatching
                    val rRes = NetworkClient.getString("https://api.discogs.com/releases/$relId", headers = headers)
                    if (!rRes.success || rRes.body.isBlank()) return@runCatching
                    val rel = JSONObject(rRes.body)

                    stateLock.withLock {
                        sourcesUsed.add("Discogs")
                        rel.optString("uri").takeIf { it.startsWith("http") }?.let { addLink("Discogs Release", it, isSocial = false) }
                        rel.optJSONArray("labels")?.let { arr ->
                            for (i in 0 until arr.length()) addExtraCredit("Record Label", arr.optJSONObject(i)?.optString("name"))
                        }
                        rel.optJSONArray("companies")?.let { arr ->
                            for (i in 0 until arr.length()) {
                                val co = arr.optJSONObject(i) ?: continue
                                val entityType = co.optString("entity_type_name").lowercase()
                                if (entityType.contains("publish")) addExtraCredit("Publisher", co.optString("name"))
                            }
                        }
                        rel.optJSONArray("extraartists")?.let { arr ->
                            for (i in 0 until arr.length()) {
                                val ea = arr.optJSONObject(i) ?: continue
                                val name = ea.optString("name")
                                val role = ea.optString("role")
                                mapExternalRoleToSchema(role).forEach { r -> addExtraCredit(r, name) }
                            }
                        }
                        onProgress?.invoke(buildSnapshot(loading = true))
                    }
                }
            }

            val lastFmJob = async {
                val apiKey = settings.lastFmApiKey.trim()
                if (apiKey.isBlank()) return@async
                runCatching {
                    val tRes = NetworkClient.getString(
                        "https://ws.audioscrobbler.com/2.0/?method=track.getInfo&api_key=${enc(apiKey)}&artist=${enc(primaryArtistName)}&track=${enc(cleanTitle(track.title))}&format=json"
                    )
                    if (tRes.success && tRes.body.isNotBlank()) {
                        val tr = JSONObject(tRes.body).optJSONObject("track")
                        if (tr != null) {
                            stateLock.withLock {
                                sourcesUsed.add("Last.fm")
                                tr.optJSONObject("toptags")?.optJSONArray("tag")?.let { tags ->
                                    for (i in 0 until minOf(tags.length(), 4)) {
                                        tags.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }?.let {
                                            genres.add(it.replaceFirstChar { c -> c.uppercase() })
                                        }
                                    }
                                }
                                tr.optJSONObject("wiki")?.optString("summary")
                                    ?.replace(Regex("""<a[^>]*>.*?</a>"""), "")
                                    ?.trim()?.takeIf { it.isNotBlank() }?.let {
                                        if (songTrivia.isBlank()) songTrivia = it
                                    }
                                onProgress?.invoke(buildSnapshot(loading = true))
                            }
                        }
                    }
                    val aRes = NetworkClient.getString(
                        "https://ws.audioscrobbler.com/2.0/?method=artist.getInfo&api_key=${enc(apiKey)}&artist=${enc(primaryArtistName)}&format=json"
                    )
                    if (aRes.success && aRes.body.isNotBlank()) {
                        val ar = JSONObject(aRes.body).optJSONObject("artist")
                        if (ar != null) {
                            stateLock.withLock {
                                sourcesUsed.add("Last.fm")
                                ar.optJSONObject("stats")?.optString("listeners")?.toLongOrNull()?.let {
                                    if (it > 0L) lastFmListeners = it
                                }
                                ar.optJSONObject("tags")?.optJSONArray("tag")?.let { tags ->
                                    for (i in 0 until minOf(tags.length(), 4)) {
                                        tags.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }?.let {
                                            genres.add(it.replaceFirstChar { c -> c.uppercase() })
                                        }
                                    }
                                }
                                ar.optJSONObject("bio")?.optString("content")
                                    ?.replace(Regex("""<a[^>]*>.*?</a>"""), "")
                                    ?.trim()?.takeIf { it.isNotBlank() }?.let {
                                        if (artistBio.isBlank()) artistBio = it
                                    }
                                ar.optString("url").takeIf { it.startsWith("http") }?.let {
                                    addLink("Last.fm", it, isSocial = false)
                                }
                                onProgress?.invoke(buildSnapshot(loading = true))
                            }
                        }
                    }
                }
            }

            val musixmatchJob = async {
                val apiKey = settings.musixmatchApiKey.trim()
                if (apiKey.isBlank()) return@async
                runCatching {
                    val mRes = NetworkClient.getString(
                        "https://api.musixmatch.com/ws/1.1/track.search?q_track=${enc(cleanTitle(track.title))}&q_artist=${enc(primaryArtistName)}&page_size=2&apikey=${enc(apiKey)}"
                    )
                    if (mRes.success && mRes.body.isNotBlank()) {
                        val tr = JSONObject(mRes.body)
                            .optJSONObject("message")?.optJSONObject("body")
                            ?.optJSONArray("track_list")?.optJSONObject(0)?.optJSONObject("track")
                        if (tr != null) {
                            stateLock.withLock {
                                sourcesUsed.add("Musixmatch")
                                tr.optJSONObject("primary_genres")?.optJSONArray("music_genre_list")
                                    ?.optJSONObject(0)?.optJSONObject("music_genre")?.optString("music_genre_name")
                                    ?.takeIf { it.isNotBlank() }?.let { genres.add(it) }
                                tr.optString("track_share_url").takeIf { it.startsWith("http") }?.let {
                                    addLink("Musixmatch", it, isSocial = false)
                                }
                                onProgress?.invoke(buildSnapshot(loading = true))
                            }
                        }
                    }
                }
            }

            mbJob.await()
            wikiJob.await()
            geniusJob.await()
            discogsJob.await()
            lastFmJob.await()
            musixmatchJob.await()
        }

        val finalData = buildSnapshot(loading = false)
        memoryCache[cacheKey] = finalData
        onProgress?.invoke(finalData)
        finalData
    }

    /**
     * Builds pre-filled 1-tap lookup links across all requested Metadata sites,
     * Regional/Streaming platforms, Official Registries, and Audio Recognition/Web Search tools.
     */
    private fun buildLookupGroups(track: TrackItem, isrc: String): List<Pair<String, List<SongLookupLink>>> {
        val rawQ = "${track.title} ${track.artist}".trim()
        val q = enc(rawQ)
        val qTitle = enc(cleanTitle(track.title))
        val qArtist = enc(track.artist.substringBefore(",").trim())
        val isrcEnc = enc(isrc.trim())

        return listOf(
            "METADATA, CREDITS & LINER NOTES" to listOf(
                SongLookupLink("MusicBrainz", "https://musicbrainz.org/search?query=$q&type=recording"),
                SongLookupLink("Discogs", "https://www.discogs.com/search/?q=$q&type=release"),
                SongLookupLink("AllMusic", "https://www.allmusic.com/search/songs/$q"),
                SongLookupLink("Rate Your Music", "https://rateyourmusic.com/search?searchterm=$q&searchtype=l"),
                SongLookupLink("Jaxsta", "https://jaxsta.com/search?query=$q"),
                SongLookupLink("Genius", "https://genius.com/search?q=$q"),
                SongLookupLink("Musixmatch", "https://www.musixmatch.com/search/$q"),
                SongLookupLink("WhoSampled", "https://www.whosampled.com/search/?q=$q"),
                SongLookupLink("SecondHandSongs", "https://secondhandsongs.com/search?search_text=$q"),
                SongLookupLink("Tunebat", "https://tunebat.com/Search?q=$q"),
                SongLookupLink("SongBPM", "https://songbpm.com/@$qArtist/$qTitle"),
            ),
            "REGIONAL & STREAMING PLATFORMS" to listOf(
                SongLookupLink("JioSaavn", "https://www.jiosaavn.com/search/song/$q"),
                SongLookupLink("Gaana", "https://gaana.com/search/$q"),
                SongLookupLink("Raaga", "https://www.raaga.com/search?q=$q"),
                SongLookupLink("Apple Music", track.appleMusicUrl.ifBlank { "https://music.apple.com/search?term=$q" }),
                SongLookupLink("Spotify", "https://open.spotify.com/search/$q"),
                SongLookupLink("YouTube Music", "https://music.youtube.com/search?q=$q"),
            ),
            "OFFICIAL INDUSTRY & COPYRIGHT REGISTRIES" to listOf(
                SongLookupLink(
                    if (isrc.isNotBlank()) "ISRC ($isrc)" else "ISRC Search",
                    if (isrc.isNotBlank()) "https://isrcsearch.ifpi.org/#!/search?isrcCode=$isrcEnc" else "https://isrcsearch.ifpi.org/#!/search?artistName=$qArtist&trackTitle=$qTitle",
                ),
                SongLookupLink("ASCAP Repertory", "https://www.ascap.com/repertory#/ace/search/title/$qTitle/performer/$qArtist"),
                SongLookupLink("BMI Repertoire", "https://repertoire.bmi.com/Search/Search?Main_Search_Text=$q"),
                SongLookupLink("IPRS (India)", "https://www.iprs.org/"),
            ),
            "AUDIO RECOGNITION & WEB SEARCH" to listOf(
                SongLookupLink("Shazam", track.shazamUrl.ifBlank { "https://www.shazam.com/search/$q" }),
                SongLookupLink("SoundHound", "https://www.soundhound.com/"),
                SongLookupLink("Google Credits", "https://www.google.com/search?q=${enc("$rawQ full song credits")}"),
            ),
        )
    }

    private fun parseWikipediaInfoboxCredits(wikitext: String): Map<String, List<String>> {
        if (wikitext.isBlank()) return emptyMap()
        val out = linkedMapOf<String, MutableList<String>>()
        val fieldRegex = Regex("""(?im)^\s*\|\s*(writer|lyrics|lyricist|composer|music|producer|executive_producer|arranger|label|mixed|mastered|remixer|orchestrator)\s*=\s*([^\n]+(?:\n(?!\s*\||\}\})[^\n]+)*)""")
        fieldRegex.findAll(wikitext).forEach { m ->
            val key = m.groupValues[1].lowercase()
            val rawVal = m.groupValues[2]
            val role = when (key) {
                "writer" -> "Songwriter / Written By"
                "lyrics", "lyricist" -> "Lyricist / Words By"
                "composer", "music" -> "Composer / Music By"
                "producer" -> "Record Producer"
                "executive_producer" -> "Executive Producer"
                "arranger" -> "Arranger / Arranged By"
                "orchestrator" -> "Orchestrator / Orchestrated By"
                "label" -> "Record Label"
                "mixed" -> "Mixing Engineer"
                "mastered" -> "Mastering Engineer"
                "remixer" -> "Remixer"
                else -> return@forEach
            }
            val names = cleanWikiValueToList(rawVal)
            if (names.isNotEmpty()) out.getOrPut(role) { mutableListOf() }.addAll(names)
        }
        return out
    }

    private fun cleanWikiValueToList(raw: String): List<String> {
        val s = raw
            .replace(Regex("""<ref[^>]*>.*?</ref>""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""<ref[^/]*/>"""), "")
            .replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""\{\{(?:hlist|flatlist|ubl|plainlist|unbulleted list|collapsible list)[^|]*\|""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\{\{[^}]*}}"""), "")
            .replace(Regex("""\[\[[^|\]]*\|([^]]+)]]"""), "$1")
            .replace(Regex("""\[\[([^]]+)]]"""), "$1")
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace("}}", "").replace("{{", "").replace("'''", "").replace("''", "")
        return s.split(Regex("""[\n*|•,]"""))
            .map { it.trim().removePrefix("and ").trim() }
            .filter { it.length in 2..60 && !it.startsWith("http") && !it.contains("=") }
            .distinct()
            .take(12)
    }

    private suspend fun mbGetJson(url: String): JSONObject? {
        mbMutex.withLock {
            val now = System.currentTimeMillis()
            val elapsed = now - lastMbRequestMs
            if (elapsed < 1200L) delay(1200L - elapsed)
            lastMbRequestMs = System.currentTimeMillis()
        }
        val headers = mapOf("User-Agent" to MB_USER_AGENT, "Accept" to "application/json")
        var res = NetworkClient.getString(url, headers = headers)
        var attempt = 0
        while (res.code == 503 && attempt < 2) {
            attempt++
            delay(1500L * attempt)
            res = NetworkClient.getString(url, headers = headers)
        }
        if (!res.success || res.body.isBlank()) return null
        return runCatching { JSONObject(res.body) }.getOrNull()
    }

    private suspend fun findMbRecordingId(isrc: String, title: String, artist: String): String? {
        if (isrc.isNotBlank()) {
            val byIsrc = mbGetJson("https://musicbrainz.org/ws/2/recording?query=isrc:${enc(isrc)}&fmt=json&limit=2")
            byIsrc?.optJSONArray("recordings")?.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }?.let { return it }
        }
        val exactQ = enc("recording:\"$title\" AND artist:\"$artist\"")
        mbGetJson("https://musicbrainz.org/ws/2/recording/?query=$exactQ&fmt=json&limit=5")
            ?.optJSONArray("recordings")?.let { pickBestMbRecording(it, title, artist)?.let { id -> return id } }
        val looseQ = enc("$title $artist")
        return mbGetJson("https://musicbrainz.org/ws/2/recording/?query=$looseQ&fmt=json&limit=5")
            ?.optJSONArray("recordings")?.let { pickBestMbRecording(it, title, artist) }
    }

    private fun pickBestMbRecording(arr: JSONArray, title: String, artist: String): String? {
        val nt = normalize(title)
        val na = normalize(artist)
        var bestId: String? = null
        var bestScore = -1
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            val rt = normalize(r.optString("title"))
            val acStr = normalize(r.optJSONArray("artist-credit")?.optJSONObject(0)?.optString("name").orEmpty())
            var score = r.optInt("score", 0)
            if (rt == nt) score += 60 else if (rt.contains(nt) || nt.contains(rt)) score += 25
            if (acStr.contains(na) || na.contains(acStr)) score += 40
            if (score > bestScore) {
                bestScore = score
                bestId = r.optString("id").takeIf { it.isNotBlank() }
            }
        }
        return if (bestScore >= 60) bestId else null
    }

    private suspend fun findMbArtistId(artist: String): String? {
        val q = enc("artist:\"$artist\"")
        return mbGetJson("https://musicbrainz.org/ws/2/artist/?query=$q&fmt=json&limit=2")
            ?.optJSONArray("artists")?.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
    }

    private fun parseMbRelations(
        rels: JSONArray?,
        addCredit: (String, String?) -> Unit,
        addLink: (String, String?, Boolean) -> Unit,
        onWorkFound: (String) -> Unit,
    ) {
        if (rels == null) return
        for (i in 0 until rels.length()) {
            val r = rels.optJSONObject(i) ?: continue
            val targetType = r.optString("target-type")
            val type = r.optString("type").lowercase()
            val attrs = buildList {
                r.optJSONArray("attributes")?.let { aa ->
                    for (j in 0 until aa.length()) add(aa.optString(j))
                }
            }
            val attrsLower = attrs.joinToString(" ").lowercase()
            when (targetType) {
                "work" -> r.optJSONObject("work")?.optString("id")?.takeIf { it.isNotBlank() }?.let(onWorkFound)
                "label" -> {
                    val lblName = r.optJSONObject("label")?.optString("name")
                    if (type.contains("publish")) addCredit("Publisher", lblName) else addCredit("Record Label", lblName)
                }
                "url" -> {
                    val url = r.optJSONObject("url")?.optString("resource").orEmpty()
                    if (url.isNotBlank()) classifyUrlLink(type, url)?.let { (lbl, isSoc) -> addLink(lbl, url, isSoc) }
                }
                "artist" -> {
                    val aName = r.optJSONObject("artist")?.optString("name") ?: continue
                    val roles = mapMbArtistRelation(type, attrsLower)
                    val displayName = if (roles.contains("Session Musician / Instrumentalist") && attrs.isNotEmpty() &&
                        !attrsLower.contains("guest") && !attrsLower.contains("additional")
                    ) "$aName (${attrs.joinToString(", ")})" else aName
                    roles.forEach { role -> addCredit(role, displayName) }
                }
            }
        }
    }

    private fun mapMbArtistRelation(type: String, attrsLower: String): List<String> {
        val out = mutableListOf<String>()
        when {
            type == "composer" -> out.add("Composer / Music By")
            type == "lyricist" || type == "librettist" -> out.add("Lyricist / Words By")
            type == "writer" -> out.add("Songwriter / Written By")
            type == "arranger" || type == "instrument arranger" -> out.add("Arranger / Arranged By")
            type == "vocal arranger" -> { out.add("Arranger / Arranged By"); out.add("Vocal Producer") }
            type == "orchestrator" -> out.add("Orchestrator / Orchestrated By")
            type == "programming" -> out.add("Programmed By / Sequenced By")
            type == "sound" || type.contains("sound design") -> out.add("Sound Designer")
            type == "translator" -> out.add("Translator / Adapted By")
            type == "copyist" || type.contains("transcription") -> out.add("Copyist / Transcription By")
            type == "vocal" -> when {
                attrsLower.contains("background") || attrsLower.contains("backing") || attrsLower.contains("harmony") -> out.add("Backing Vocals / Harmony Vocals")
                attrsLower.contains("choir") || attrsLower.contains("chorus") -> out.add("Choir / Ensemble")
                attrsLower.contains("rap") || attrsLower.contains("spoken") -> out.add("Rap / MC")
                else -> out.add("Lead Vocals")
            }
            type == "instrument" || type == "performer" -> out.add("Session Musician / Instrumentalist")
            type == "chorus master" || type == "choir" || type == "ensemble" -> out.add("Choir / Ensemble")
            type == "rap" -> out.add("Rap / MC")
            type == "producer" -> when {
                attrsLower.contains("executive") -> out.add("Executive Producer")
                attrsLower.contains("vocal") -> out.add("Vocal Producer")
                else -> out.add("Record Producer")
            }
            type == "executive producer" -> out.add("Executive Producer")
            type == "vocal producer" -> out.add("Vocal Producer")
            type == "conductor" || type == "music director" || type == "artistic director" -> out.add("Conductor / Music Director")
            type == "remixer" || type == "remix" -> out.add("Remixer")
            type == "recording" || type == "tracker" -> out.add("Recording / Tracking Engineer")
            type == "mix" || type == "mixing" -> out.add("Mixing Engineer")
            type == "mastering" -> out.add("Mastering Engineer")
            type == "audio" || type == "engineer" -> {
                if (attrsLower.contains("assistant")) out.add("Assistant Engineer / Tape Op")
                else out.add("Recording / Tracking Engineer")
            }
            type == "editor" || type == "editing" || type == "restoration" -> out.add("Audio Editor / Restoration")
            type == "publishing" || type == "publisher" -> out.add("Publisher")
            type.contains("a&r") || type.contains("management") -> out.add("A&R / Management")
            type.contains("art direction") || type.contains("design") || type.contains("cover") -> out.add("Art Director / Cover Designer")
            type.contains("photo") -> out.add("Photographer")
            type.contains("liner") || type.contains("notes") -> out.add("Liner Notes")
        }
        if (attrsLower.contains("assistant") && out.isNotEmpty() && !out.contains("Assistant Engineer / Tape Op")) {
            out.add("Assistant Engineer / Tape Op")
        }
        return out
    }

    private fun mapExternalRoleToSchema(rawLabel: String): List<String> {
        val l = rawLabel.lowercase()
        val out = mutableListOf<String>()
        when {
            l.contains("executive producer") -> out.add("Executive Producer")
            l.contains("vocal producer") -> out.add("Vocal Producer")
            l.contains("producer") -> out.add("Record Producer")
            l.contains("written") || l.contains("songwriter") -> out.add("Songwriter / Written By")
            l.contains("composer") || l.contains("music by") -> out.add("Composer / Music By")
            l.contains("lyricist") || l.contains("lyrics by") || l.contains("words by") -> out.add("Lyricist / Words By")
            l.contains("orchestrat") -> out.add("Orchestrator / Orchestrated By")
            l.contains("arrang") -> out.add("Arranger / Arranged By")
            l.contains("beatmaker") || l.contains("beats by") -> out.add("Beatmaker / Beats")
            l.contains("programm") || l.contains("sequenc") -> out.add("Programmed By / Sequenced By")
            l.contains("sound design") -> out.add("Sound Designer")
            l.contains("translat") || l.contains("adapt") -> out.add("Translator / Adapted By")
            l.contains("copyist") || l.contains("transcript") -> out.add("Copyist / Transcription By")
            l.contains("backing") || l.contains("background") || l.contains("harmony") -> out.add("Backing Vocals / Harmony Vocals")
            l.contains("lead vocal") -> out.add("Lead Vocals")
            l.contains("choir") || l.contains("ensemble") -> out.add("Choir / Ensemble")
            l.contains("rap") || l.contains("mc") -> out.add("Rap / MC")
            l.contains("vocal") -> out.add("Lead Vocals")
            l.contains("guitar") || l.contains("bass") || l.contains("drum") || l.contains("piano") ||
                l.contains("keyboard") || l.contains("synth") || l.contains("violin") || l.contains("flute") ||
                l.contains("instrument") || l.contains("musician") || l.contains("strings") -> out.add("Session Musician / Instrumentalist")
            l.contains("conductor") || l.contains("music director") -> out.add("Conductor / Music Director")
            l.contains("remix") -> out.add("Remixer")
            l.contains("assistant") || l.contains("tape op") -> out.add("Assistant Engineer / Tape Op")
            l.contains("master") -> out.add("Mastering Engineer")
            l.contains("mix") -> out.add("Mixing Engineer")
            l.contains("edit") || l.contains("restor") -> out.add("Audio Editor / Restoration")
            l.contains("record") || l.contains("tracking") || l.contains("engineer") -> out.add("Recording / Tracking Engineer")
            l.contains("publish") -> out.add("Publisher")
            l.contains("label") || l.contains("distributed") -> out.add("Record Label")
            l.contains("a&r") || l.contains("manag") -> out.add("A&R / Management")
            l.contains("art director") || l.contains("cover") || l.contains("design") || l.contains("artwork") -> out.add("Art Director / Cover Designer")
            l.contains("photo") -> out.add("Photographer")
            l.contains("liner") -> out.add("Liner Notes")
        }
        return out
    }

    private fun classifyUrlLink(mbType: String, url: String): Pair<String, Boolean>? {
        val u = url.lowercase()
        return when {
            u.contains("instagram.com/") -> "Instagram" to true
            u.contains("twitter.com/") || u.contains("x.com/") -> "X (Twitter)" to true
            u.contains("youtube.com/") || u.contains("youtu.be/") -> "YouTube" to true
            u.contains("facebook.com/") -> "Facebook" to true
            u.contains("tiktok.com/") -> "TikTok" to true
            u.contains("threads.net/") -> "Threads" to true
            u.contains("soundcloud.com/") -> "SoundCloud" to true
            u.contains("bandcamp.com") -> "Bandcamp" to true
            u.contains("open.spotify.com/") -> "Spotify" to false
            u.contains("music.apple.com/") -> "Apple Music" to false
            u.contains("deezer.com/") -> "Deezer" to false
            u.contains("tidal.com/") -> "Tidal" to false
            u.contains("music.amazon.") -> "Amazon Music" to false
            u.contains("genius.com/") -> "Genius" to false
            u.contains("wikipedia.org/") -> "Wikipedia" to false
            u.contains("wikidata.org/") -> "Wikidata" to false
            u.contains("discogs.com/") -> "Discogs" to false
            u.contains("imdb.com/name/") -> "IMDb" to false
            u.contains("last.fm/") -> "Last.fm" to false
            u.contains("allmusic.com/") -> "AllMusic" to false
            mbType == "official homepage" -> "Official Website" to true
            mbType == "social network" -> "Social Profile" to true
            else -> null
        }
    }

    private fun linkSortRank(label: String): Int = when (label) {
        "Official Website" -> 0
        "Instagram" -> 1
        "X (Twitter)" -> 2
        "YouTube" -> 3
        "Facebook" -> 4
        "TikTok" -> 5
        "Threads" -> 6
        "SoundCloud" -> 7
        "Bandcamp" -> 8
        "Spotify" -> 10
        "Apple Music" -> 11
        "Deezer" -> 12
        "Tidal" -> 13
        "JioSaavn Song" -> 14
        "Wikipedia" -> 20
        "Genius" -> 21
        else -> 30
    }

    private fun normalizeWebsiteUrl(raw: String): String? {
        val t = raw.trim()
        if (t.isBlank() || t == "null") return null
        return if (t.startsWith("http://") || t.startsWith("https://")) t else "https://$t"
    }

    private fun normalizeSocialUrl(raw: String, prefix: String): String? {
        val t = raw.trim()
        if (t.isBlank() || t == "null") return null
        if (t.startsWith("http://") || t.startsWith("https://")) return t
        return prefix + t.substringAfterLast("/").removePrefix("@")
    }

    private fun splitArtists(artistStr: String, titleStr: String): Pair<List<String>, List<String>> {
        val primaries = mutableListOf<String>()
        val featured = mutableListOf<String>()
        val featRegex = Regex("""(?i)\s*\(?feat\.?\s+([^)]+)\)?|\s+ft\.?\s+(.+)$""")
        featRegex.find(titleStr)?.let { m ->
            val f = m.groupValues[1].ifBlank { m.groupValues[2] }
            f.split(",", "&", " and ").map { it.trim() }.filter { it.isNotBlank() }.forEach { featured.add(it) }
        }
        val fromArtist = featRegex.find(artistStr)
        val mainPart = if (fromArtist != null) {
            val f = fromArtist.groupValues[1].ifBlank { fromArtist.groupValues[2] }
            f.split(",", "&", " and ").map { it.trim() }.filter { it.isNotBlank() }.forEach { featured.add(it) }
            artistStr.substring(0, fromArtist.range.first)
        } else artistStr
        mainPart.split(",", "&", " x ", " X ").map { it.trim() }.filter { it.isNotBlank() }.forEach { primaries.add(it) }
        return primaries.distinct() to featured.distinct()
    }

    private fun extractLabelFromCopyright(copyright: String): String? {
        if (copyright.isBlank()) return null
        val cleaned = copyright.replace(Regex("""[℗©]"""), "").trim()
        val licenseIdx = cleaned.indexOf("under exclusive license to ", ignoreCase = true)
        if (licenseIdx >= 0) {
            return cleaned.substring(licenseIdx + "under exclusive license to ".length).trim().takeIf { it.isNotBlank() }
        }
        return cleaned.replace(Regex("""^\d{4}\s+"""), "").trim().takeIf { it.isNotBlank() }
    }

    private fun extractPublisherFromCopyright(copyright: String): String? {
        val idx = copyright.indexOf("©")
        if (idx < 0) return null
        return copyright.substring(idx + 1).trim().replace(Regex("""^\d{4}\s+"""), "").trim().takeIf { it.isNotBlank() }
    }

    private fun pickBestDeezer(arr: JSONArray, title: String, artist: String): JSONObject? {
        val nt = normalize(cleanTitle(title))
        val na = normalize(artist)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val dt = normalize(cleanTitle(o.optString("title")))
            val da = normalize(o.optJSONObject("artist")?.optString("name").orEmpty())
            if ((dt == nt || dt.contains(nt) || nt.contains(dt)) && (da.contains(na) || na.contains(da))) return o
        }
        return arr.optJSONObject(0)
    }

    private fun pickBestJioSaavn(arr: JSONArray, title: String, artist: String): JSONObject? {
        val nt = normalize(cleanTitle(title))
        val na = normalize(artist)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val dt = normalize(cleanTitle(o.optString("title")))
            val sub = normalize(o.optString("subtitle"))
            if ((dt == nt || dt.contains(nt) || nt.contains(dt)) && sub.contains(na)) return o
        }
        return arr.optJSONObject(0)
    }

    private fun pickBestItunes(arr: JSONArray, title: String, artist: String): JSONObject? {
        val nt = normalize(cleanTitle(title))
        val na = normalize(artist)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val dt = normalize(cleanTitle(o.optString("trackName")))
            val da = normalize(o.optString("artistName"))
            if ((dt == nt || dt.contains(nt) || nt.contains(dt)) && (da.contains(na) || na.contains(da))) return o
        }
        return arr.optJSONObject(0)
    }

    private fun pickBestWikidataEntity(arr: JSONArray, artist: String): JSONObject? {
        val na = normalize(artist)
        val musicKeywords = listOf("singer", "musician", "band", "composer", "rapper", "songwriter", "producer", "dj", "duo", "group", "artist", "vocalist", "music")
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val label = normalize(o.optString("label"))
            val desc = o.optString("description").lowercase()
            if (label == na && musicKeywords.any { desc.contains(it) }) return o
        }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val desc = o.optString("description").lowercase()
            if (musicKeywords.any { desc.contains(it) }) return o
        }
        return arr.optJSONObject(0)
    }

    private fun fetchMemberThumbnailsBatch(names: List<String>): Map<String, String> {
        if (names.isEmpty()) return emptyMap()
        val out = mutableMapOf<String, String>()
        names.take(20).chunked(12).forEach { batch ->
            runCatching {
                val titles = batch.joinToString("|") { it.trim() }
                val res = NetworkClient.getString(
                    "https://en.wikipedia.org/w/api.php?action=query&prop=pageimages&pithumbsize=300&redirects=1&format=json&titles=${enc(titles)}"
                )
                if (!res.success || res.body.isBlank()) return@runCatching
                val query = JSONObject(res.body).optJSONObject("query") ?: return@runCatching
                val normMap = mutableMapOf<String, String>()
                query.optJSONArray("normalized")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        normMap[o.optString("to")] = o.optString("from")
                    }
                }
                val redirMap = mutableMapOf<String, String>()
                query.optJSONArray("redirects")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        redirMap[o.optString("to")] = o.optString("from")
                    }
                }
                val pages = query.optJSONObject("pages") ?: return@runCatching
                pages.keys().forEach { key ->
                    val page = pages.optJSONObject(key) ?: return@forEach
                    val title = page.optString("title")
                    val thumb = page.optJSONObject("thumbnail")?.optString("source").orEmpty()
                    if (thumb.isBlank() || thumb.contains(".svg", ignoreCase = true)) return@forEach
                    out[title.lowercase()] = thumb
                    redirMap[title]?.let { from ->
                        out[from.lowercase()] = thumb
                        normMap[from]?.let { orig -> out[orig.lowercase()] = thumb }
                    }
                    normMap[title]?.let { orig -> out[orig.lowercase()] = thumb }
                }
            }
        }
        return out
    }

    fun getCachedArtistProfile(memberName: String, knownMbArtistId: String = ""): ArtistInfo? {
        val exactKey = "${memberName.trim().lowercase()}::${knownMbArtistId.trim()}"
        artistProfileCache[exactKey]?.let { return it }
        val prefix = "${memberName.trim().lowercase()}::"
        return artistProfileCache.entries.firstOrNull { it.key.startsWith(prefix) }?.value
    }

    private fun isValidArtistPhotoUrl(raw: String?): Boolean {
        val u = raw?.trim().orEmpty()
        if (!u.startsWith("http://") && !u.startsWith("https://")) return false
        val low = u.lowercase()
        return !low.contains(".svg") &&
            !low.contains("placeholder") &&
            !low.contains("no_image") &&
            !low.contains("default_avatar") &&
            !low.contains("d41d8cd98f00b204e9800998ecf8427e") &&
            !low.contains("/artist//") &&
            !low.contains("blank.png") &&
            !low.contains("blank.jpg")
    }

    private fun isMatchingWikiTitle(wikiTitle: String, memberName: String, realName: String = ""): Boolean {
        val baseTitle = wikiTitle.substringBefore("(").trim()
        val nt = normalize(baseTitle)
        val nm = normalize(memberName)
        if (nt.isBlank() || nm.isBlank()) return false
        if (nt == nm) return true
        val nr = normalize(realName)
        if (nr.isNotBlank() && nt == nr) return true
        return false
    }

    private fun mentionsNameWordBoundary(text: String, name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return false
        val pattern = Regex("""(?i)(?<![A-Za-z0-9])${Regex.escape(trimmed)}(?![A-Za-z0-9])""")
        return pattern.containsMatchIn(text)
    }

    /**
     * Loads a verified ArtistInfo profile for any tapped group member (e.g. BTS -> Jin / V / Jungkook).
     * Strictly verifies identity across MusicBrainz, Wikidata, Wikipedia, TheAudioDB, and Deezer so
     * short names (like "V", "Jin", "RM") never receive another artist's bio, photo, or origin.
     */
    suspend fun fetchArtistProfile(
        memberName: String,
        knownMbArtistId: String = "",
        initialImageUrl: String = "",
        initialRole: String = "",
        groupName: String = "",
        onProgress: ((ArtistInfo) -> Unit)? = null,
    ): ArtistInfo = withContext(Dispatchers.IO) {
        val cacheKey = "${memberName.trim().lowercase()}::${knownMbArtistId.trim()}"
        artistProfileCache[cacheKey]?.let { cached ->
            onProgress?.invoke(cached)
            return@withContext cached
        }

        val stateLock = Mutex()
        val linksByLabel = linkedMapOf<String, ArtistProfileLink>()
        val genresMap = linkedMapOf<String, String>()
        val cleanInitialImg = initialImageUrl.takeIf { isValidArtistPhotoUrl(it) }.orEmpty()
        var type = "Person"
        var memberRole = initialRole.takeIf {
            it.isNotBlank() && !it.equals("original", ignoreCase = true) && !it.equals("founder", ignoreCase = true)
        }.orEmpty()
        var realName = ""
        var birthDate = ""
        var origin = ""
        var activeSince = ""
        var bio = ""
        var bioFromWikiOrWeb = false
        var imageUrl = cleanInitialImg
        var heroImageUrl = cleanInitialImg
        var imageFromVerifiedWiki = false
        var topTracks: List<TrackItem> = emptyList()
        var verified = knownMbArtistId.isNotBlank()
        var mbId = knownMbArtistId
        var exactMbWikiTitle = ""
        var mbWikidataId = ""

        fun addGenre(raw: String?) {
            val clean = raw?.trim()?.takeIf { it.isNotBlank() && it != "null" } ?: return
            genresMap.putIfAbsent(clean.lowercase(), clean)
        }

        fun addLink(label: String, rawUrl: String?, isSocial: Boolean) {
            if (!GLOBAL_CONNECT_LABELS.contains(label)) return
            val url = rawUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return
            val key = label.lowercase()
            val existing = linksByLabel[key]
            if (existing != null) {
                val existingGeneric = existing.url.contains("/search") || existing.url.contains("?q=")
                val newDirect = !url.contains("/search") && !url.contains("?q=")
                if (!existingGeneric || !newDirect) return
            }
            linksByLabel[key] = ArtistProfileLink(label = label, url = url, isSocial = isSocial)
        }

        fun snapshot(): ArtistInfo {
            val orderedLinks = linksByLabel.values.sortedWith(
                compareBy<ArtistProfileLink> { !it.isSocial }
                    .thenBy { linkSortRank(it.label) }
                    .thenBy { it.label }
            )
            return ArtistInfo(
                name = memberName,
                type = type,
                realName = realName,
                birthDate = birthDate,
                memberRole = memberRole,
                origin = origin,
                activeSince = activeSince,
                genres = genresMap.values.toList().take(8),
                bio = bio,
                imageUrl = imageUrl,
                heroImageUrl = heroImageUrl.ifBlank { imageUrl },
                galleryUrls = emptyList(),
                mbArtistId = mbId,
                topTracks = topTracks,
                members = emptyList(),
                verified = verified,
                profileLinks = orderedLinks,
            )
        }

        onProgress?.invoke(snapshot())

        // STEP 1: Fetch authoritative MusicBrainz identity, origin, birth date, aliases & Wikipedia/Wikidata links FIRST
        runCatching {
            val aid = mbId.ifBlank { findMbArtistId(memberName).orEmpty() }
            if (aid.isNotBlank()) {
                val art = mbGetJson("https://musicbrainz.org/ws/2/artist/$aid?inc=url-rels+genres+tags+aliases&fmt=json")
                if (art != null) {
                    stateLock.withLock {
                        mbId = aid
                        verified = true
                        art.optString("type").takeIf { it.isNotBlank() }?.let { type = it }
                        if (realName.isBlank()) {
                            art.optJSONArray("aliases")?.let { arr ->
                                for (i in 0 until arr.length()) {
                                    val al = arr.optJSONObject(i) ?: continue
                                    if (al.optString("type").equals("Legal name", ignoreCase = true)) {
                                        val nm = al.optString("name").trim()
                                        if (nm.isNotBlank() && !nm.equals(memberName, ignoreCase = true)) {
                                            realName = nm
                                            break
                                        }
                                    }
                                }
                            }
                        }
                        val aName = art.optJSONObject("area")?.optString("name").orEmpty()
                        val bName = art.optJSONObject("begin-area")?.optString("name").orEmpty()
                        val mbOrigin = listOf(bName, aName).filter { it.isNotBlank() }.distinct().joinToString(", ")
                            .ifBlank { art.optString("country") }
                        if (mbOrigin.isNotBlank()) origin = mbOrigin
                        art.optJSONObject("life-span")?.let { ls ->
                            val rawBegin = ls.optString("begin").trim()
                            if (rawBegin.isNotBlank()) {
                                if (birthDate.isBlank()) birthDate = formatIsoBirthDate(rawBegin)
                                val yr = rawBegin.take(4)
                                if (yr.length == 4 && activeSince.isBlank()) activeSince = "Since $yr"
                            }
                        }
                        art.optJSONArray("genres")?.let { gArr ->
                            for (i in 0 until minOf(gArr.length(), 5)) {
                                addGenre(gArr.optJSONObject(i)?.optString("name")?.replaceFirstChar { it.uppercase() })
                            }
                        }
                        art.optJSONArray("relations")?.let { rels ->
                            for (i in 0 until rels.length()) {
                                val r = rels.optJSONObject(i) ?: continue
                                if (r.optString("target-type") != "url") continue
                                val rType = r.optString("type")
                                val url = r.optJSONObject("url")?.optString("resource").orEmpty()
                                if (url.isBlank()) continue
                                if (rType.equals("wikipedia", ignoreCase = true) && url.contains("en.wikipedia.org/wiki/")) {
                                    exactMbWikiTitle = java.net.URLDecoder.decode(
                                        url.substringAfter("en.wikipedia.org/wiki/").substringBefore("#"),
                                        "UTF-8"
                                    ).replace('_', ' ')
                                } else if (rType.equals("wikidata", ignoreCase = true) && url.contains("wikidata.org/wiki/")) {
                                    mbWikidataId = url.substringAfter("wikidata.org/wiki/").substringBefore("/").substringBefore("?").trim()
                                }
                                classifyUrlLink(rType, url)?.let { (lbl, isSoc) -> addLink(lbl, url, isSocial = isSoc) }
                            }
                        }
                        onProgress?.invoke(snapshot())
                    }
                }
            }
        }

        // Resolve exact English Wikipedia title from MusicBrainz's Wikidata link if Wikipedia wasn't directly linked
        if (exactMbWikiTitle.isBlank() && mbWikidataId.isNotBlank()) {
            runCatching {
                val wdRes = NetworkClient.getString(
                    "https://www.wikidata.org/w/api.php?action=wbgetentities&ids=${enc(mbWikidataId)}&props=sitelinks&format=json"
                )
                if (wdRes.success && wdRes.body.isNotBlank()) {
                    val enTitle = JSONObject(wdRes.body)
                        .optJSONObject("entities")
                        ?.optJSONObject(mbWikidataId)
                        ?.optJSONObject("sitelinks")
                        ?.optJSONObject("enwiki")
                        ?.optString("title")
                        .orEmpty()
                    if (enTitle.isNotBlank()) exactMbWikiTitle = enTitle
                }
            }
        }

        // STEP 2: Fetch verified Wikipedia bio + portrait, strictly verified TheAudioDB & Deezer in parallel
        coroutineScope {
            val wikiJob = async {
                runCatching {
                    val musicKeywords = listOf("singer", "musician", "band", "composer", "rapper", "songwriter", "producer", "dj", "vocalist", "artist", "idol")
                    fun fetchSummary(title: String): JSONObject? {
                        val res = NetworkClient.getString("https://en.wikipedia.org/api/rest_v1/page/summary/${enc(title.replace(' ', '_'))}")
                        if (!res.success || res.body.isBlank()) return null
                        val obj = runCatching { JSONObject(res.body) }.getOrNull() ?: return null
                        if (obj.optString("type").equals("disambiguation", ignoreCase = true)) return null
                        return obj.takeIf { it.optString("extract").isNotBlank() }
                    }

                    var w: JSONObject? = null
                    // 2a. Authoritative title directly from MusicBrainz / Wikidata
                    if (exactMbWikiTitle.isNotBlank()) {
                        w = fetchSummary(exactMbWikiTitle)
                    }
                    // 2b. Exact direct page match (only if title & content genuinely match this artist!)
                    if (w == null) {
                        val direct = fetchSummary(memberName)
                        if (direct != null) {
                            val title = direct.optString("title")
                            val blob = "${direct.optString("description")} ${direct.optString("extract")}".lowercase()
                            val groupOk = groupName.isBlank() || blob.contains(groupName.lowercase())
                            if (isMatchingWikiTitle(title, memberName, realName) &&
                                musicKeywords.any { blob.contains(it) } &&
                                groupOk
                            ) {
                                w = direct
                            }
                        }
                    }
                    // 2c. Exact intitle Wikipedia search (e.g. intitle:"Jin" BTS singer -> "Jin (singer)")
                    if (w == null) {
                        val searchQuery = if (groupName.isNotBlank()) {
                            "intitle:\"$memberName\" $groupName singer"
                        } else {
                            "intitle:\"$memberName\" singer musician rapper"
                        }
                        val sr = NetworkClient.getString(
                            "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=${enc(searchQuery)}&format=json&srlimit=6"
                        )
                        val hits = if (sr.success && sr.body.isNotBlank()) {
                            runCatching { JSONObject(sr.body) }.getOrNull()?.optJSONObject("query")?.optJSONArray("search")
                        } else null
                        if (hits != null) {
                            for (i in 0 until hits.length()) {
                                val h = hits.optJSONObject(i) ?: continue
                                val ht = h.optString("title")
                                val snip = h.optString("snippet").lowercase()
                                if (!isMatchingWikiTitle(ht, memberName, realName)) continue
                                if (!musicKeywords.any { snip.contains(it) } &&
                                    (groupName.isBlank() || !snip.contains(groupName.lowercase()))
                                ) continue
                                val cand = fetchSummary(ht) ?: continue
                                val candBlob = "${cand.optString("description")} ${cand.optString("extract")}".lowercase()
                                val groupHit = groupName.isBlank() || candBlob.contains(groupName.lowercase())
                                if (groupHit && musicKeywords.any { candBlob.contains(it) }) {
                                    w = cand
                                    break
                                }
                            }
                        }
                    }
                    // 2d. Broader fallback search STILL strictly enforcing matching base title!
                    if (w == null && groupName.isNotBlank()) {
                        val sr = NetworkClient.getString(
                            "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=${enc("$memberName $groupName")}&format=json&srlimit=8"
                        )
                        val hits = if (sr.success && sr.body.isNotBlank()) {
                            runCatching { JSONObject(sr.body) }.getOrNull()?.optJSONObject("query")?.optJSONArray("search")
                        } else null
                        if (hits != null) {
                            for (i in 0 until hits.length()) {
                                val h = hits.optJSONObject(i) ?: continue
                                val ht = h.optString("title")
                                if (!isMatchingWikiTitle(ht, memberName, realName)) continue
                                val cand = fetchSummary(ht) ?: continue
                                val candBlob = "${cand.optString("description")} ${cand.optString("extract")}".lowercase()
                                if (candBlob.contains(groupName.lowercase()) && musicKeywords.any { candBlob.contains(it) }) {
                                    w = cand
                                    break
                                }
                            }
                        }
                    }

                    if (w != null) {
                        val extract = w.optString("extract").trim()
                        val thumb = w.optJSONObject("thumbnail")?.optString("source")
                            ?.takeIf { isValidArtistPhotoUrl(it) }.orEmpty()
                        val orig = w.optJSONObject("originalimage")?.optString("source")
                            ?.takeIf { isValidArtistPhotoUrl(it) }.orEmpty()
                        val pageUrl = w.optJSONObject("content_urls")?.optJSONObject("desktop")?.optString("page").orEmpty()
                        val extractedReal = Regex("""^([A-Z][\p{L}' .-]{2,42}?)(?:,\s*(?:known|better known|also known|professionally|mononymously)|\s+is\s+a)""")
                            .find(extract)
                            ?.groupValues
                            ?.getOrNull(1)
                            ?.trim()
                            ?.takeIf { !it.equals(memberName, ignoreCase = true) && it.contains(" ") }
                            .orEmpty()
                        stateLock.withLock {
                            verified = true
                            bio = extract
                            bioFromWikiOrWeb = true
                            if (realName.isBlank() && extractedReal.isNotBlank()) realName = extractedReal
                            val bestImg = orig.ifBlank { thumb }
                            if (bestImg.isNotBlank()) {
                                imageUrl = thumb.ifBlank { orig }
                                heroImageUrl = bestImg
                                imageFromVerifiedWiki = true
                            }
                            if (pageUrl.isNotBlank()) addLink("Wikipedia", pageUrl, isSocial = false)
                            onProgress?.invoke(snapshot())
                        }
                    } else {
                        val ddgQ = if (groupName.isNotBlank()) "$memberName $groupName" else "$memberName singer musician"
                        val ddgRes = NetworkClient.getString(
                            "https://api.duckduckgo.com/?q=${enc(ddgQ)}&format=json&no_html=1&skip_disambig=1"
                        )
                        val ddg = if (ddgRes.success && ddgRes.body.isNotBlank()) runCatching { JSONObject(ddgRes.body) }.getOrNull() else null
                        val absText = ddg?.optString("AbstractText")?.trim().orEmpty()
                        val heading = ddg?.optString("Heading")?.trim().orEmpty()
                        val nameMatches = mentionsNameWordBoundary(absText, memberName) ||
                            (heading.isNotBlank() && isMatchingWikiTitle(heading, memberName, realName))
                        val groupMatches = groupName.isBlank() || absText.contains(groupName, ignoreCase = true)
                        if (absText.length >= 40 && nameMatches && groupMatches) {
                            stateLock.withLock {
                                if (!bioFromWikiOrWeb) {
                                    bio = absText
                                    bioFromWikiOrWeb = true
                                }
                                onProgress?.invoke(snapshot())
                            }
                        }
                    }
                }
            }

            // Strictly validate TheAudioDB: reject mismatched or unverified short-name artists (e.g. UK band "V" -> London!)
            val audioDbJob = async {
                runCatching {
                    val res = NetworkClient.getString("https://www.theaudiodb.com/api/v1/json/123/search.php?s=${enc(memberName)}")
                    if (!res.success || res.body.isBlank()) return@runCatching
                    val artistsArr = JSONObject(res.body).optJSONArray("artists") ?: return@runCatching
                    var matchedObj: JSONObject? = null
                    val targetNorm = normalize(memberName)
                    for (i in 0 until artistsArr.length()) {
                        val cand = artistsArr.optJSONObject(i) ?: continue
                        val adbMbId = cand.optString("strMusicBrainzID").trim().takeIf { it.isNotBlank() && it != "null" }.orEmpty()
                        val adbName = normalize(cand.optString("strArtist"))
                        val adbBio = cand.optString("strBiographyEN").orEmpty()
                        val mbExact = mbId.isNotBlank() && adbMbId.equals(mbId, ignoreCase = true)
                        val bioConfirmsGroup = groupName.isNotBlank() && adbBio.contains(groupName, ignoreCase = true)
                        if (mbExact) {
                            matchedObj = cand
                            break
                        }
                        if (adbMbId.isBlank() && adbName == targetNorm && (bioConfirmsGroup || (groupName.isBlank() && targetNorm.length >= 5))) {
                            matchedObj = cand
                            break
                        }
                    }
                    val a = matchedObj ?: return@runCatching
                    stateLock.withLock {
                        verified = true
                        addGenre(a.optString("strGenre"))
                        addGenre(a.optString("strStyle"))
                        if (origin.isBlank()) a.optString("strCountry").takeIf { it.isNotBlank() && it != "null" }?.let { origin = it }
                        if (!bioFromWikiOrWeb && bio.isBlank()) {
                            a.optString("strBiographyEN").takeIf { it.isNotBlank() && it != "null" }?.let { bio = it.trim() }
                        }
                        val thumb = a.optString("strArtistThumb").takeIf { isValidArtistPhotoUrl(it) }
                        val fanart = a.optString("strArtistFanart").takeIf { isValidArtistPhotoUrl(it) }
                        val wide = a.optString("strArtistWideThumb").takeIf { isValidArtistPhotoUrl(it) }
                        if (!imageFromVerifiedWiki) {
                            if (heroImageUrl.isBlank()) (fanart ?: wide ?: thumb)?.let { heroImageUrl = it }
                            if (imageUrl.isBlank()) thumb?.let { imageUrl = it }
                        }
                        normalizeWebsiteUrl(a.optString("strWebsite"))?.let { addLink("Official Website", it, isSocial = true) }
                        normalizeSocialUrl(a.optString("strFacebook"), "https://www.facebook.com/")?.let { addLink("Facebook", it, isSocial = true) }
                        normalizeSocialUrl(a.optString("strTwitter"), "https://x.com/")?.let { addLink("X (Twitter)", it, isSocial = true) }
                        onProgress?.invoke(snapshot())
                    }
                }
            }

            // Strictly match Deezer artist by normalized name + highest fan count (never blindly grab data[0]!)
            val deezerJob = async {
                runCatching {
                    val sRes = NetworkClient.getString("https://api.deezer.com/search/artist?q=${enc(memberName)}&limit=8")
                    if (!sRes.success || sRes.body.isBlank()) return@runCatching
                    val dataArr = JSONObject(sRes.body).optJSONArray("data") ?: return@runCatching
                    val targetNorm = normalize(memberName)
                    var bestObj: JSONObject? = null
                    var bestFans = -1L
                    for (i in 0 until dataArr.length()) {
                        val cand = dataArr.optJSONObject(i) ?: continue
                        if (normalize(cand.optString("name")) != targetNorm) continue
                        val fans = cand.optLong("nb_fan", 0L)
                        if (fans > bestFans) {
                            bestFans = fans
                            bestObj = cand
                        }
                    }
                    val first = bestObj ?: return@runCatching
                    val id = first.optLong("id", 0L)
                    if (id <= 0L) return@runCatching
                    val pic = first.optString("picture_xl").ifBlank { first.optString("picture_big") }
                        .takeIf { isValidArtistPhotoUrl(it) }.orEmpty()
                    val link = first.optString("link")
                    val tracks = mutableListOf<TrackItem>()
                    val tRes = NetworkClient.getString("https://api.deezer.com/artist/$id/top?limit=5")
                    if (tRes.success && tRes.body.isNotBlank()) {
                        val tArr = JSONObject(tRes.body).optJSONArray("data")
                        if (tArr != null) {
                            for (i in 0 until tArr.length()) {
                                val t = tArr.optJSONObject(i) ?: continue
                                val title = t.optString("title")
                                if (title.isBlank()) continue
                                val alb = t.optJSONObject("album")
                                tracks.add(
                                    TrackItem(
                                        id = "dz_${t.optLong("id")}",
                                        title = title,
                                        artist = t.optJSONObject("artist")?.optString("name").orEmpty().ifBlank { memberName },
                                        album = alb?.optString("title").orEmpty(),
                                        artworkUrl = alb?.optString("cover_big")?.ifBlank { alb.optString("cover_medium") }.orEmpty(),
                                        previewUrl = t.optString("preview"),
                                        durationMs = t.optLong("duration", 0L) * 1000L,
                                    )
                                )
                            }
                        }
                    }
                    stateLock.withLock {
                        if (pic.isNotBlank() && !imageFromVerifiedWiki) {
                            if (imageUrl.isBlank()) imageUrl = pic
                            if (heroImageUrl.isBlank()) heroImageUrl = pic
                        }
                        if (link.startsWith("http")) addLink("Deezer", link, isSocial = false)
                        if (tracks.isNotEmpty() && memberName.length > 2) topTracks = tracks
                        onProgress?.invoke(snapshot())
                    }
                }
            }

            wikiJob.await()
            audioDbJob.await()
            deezerJob.await()
        }

        val finalProfile = snapshot()
        if (finalProfile.bio.isNotBlank() || finalProfile.mbArtistId.isNotBlank() || finalProfile.imageUrl.isNotBlank()) {
            artistProfileCache[cacheKey] = finalProfile
        }
        onProgress?.invoke(finalProfile)
        finalProfile
    }

    private fun cleanTitle(t: String): String =
        t.replace(Regex("""\s*\([^)]*(feat|ft\.|remix|version|live)[^)]*\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\[[^\]]*]"""), "")
            .trim()

    private fun normalize(s: String): String =
        s.lowercase().replace(Regex("""[^a-z0-9]"""), "")

    private fun formatIsoBirthDate(raw: String): String {
        val clean = raw.trim()
        val full = Regex("""^(\d{4})-(\d{2})-(\d{2})$""").matchEntire(clean)
        if (full != null) {
            val y = full.groupValues[1]
            val m = full.groupValues[2].toIntOrNull() ?: return clean
            val d = full.groupValues[3].toIntOrNull() ?: return clean
            val months = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
            if (m in 1..12) return "${months[m - 1]} $d, $y"
        }
        val ym = Regex("""^(\d{4})-(\d{2})$""").matchEntire(clean)
        if (ym != null) {
            val y = ym.groupValues[1]
            val m = ym.groupValues[2].toIntOrNull() ?: return clean
            val months = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
            if (m in 1..12) return "${months[m - 1]} $y"
        }
        return clean.take(4)
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
