package com.shazam.clone.recognition

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.shazam.clone.data.NetworkClient
import com.shazam.clone.model.TrackItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class YouTubePlayStatus {
    IDLE,
    RESOLVING,
    BUFFERING,
    PLAYING,
    PAUSED,
    UNAVAILABLE,
}

data class YouTubePlaybackState(
    val trackId: String? = null,
    val status: YouTubePlayStatus = YouTubePlayStatus.IDLE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val videoId: String? = null,
    val matchedTitle: String? = null,
    val errorMessage: String? = null,
) {
    val isPlaying: Boolean get() = status == YouTubePlayStatus.PLAYING
    val isBuffering: Boolean get() = status == YouTubePlayStatus.RESOLVING || status == YouTubePlayStatus.BUFFERING
    val isUnavailable: Boolean get() = status == YouTubePlayStatus.UNAVAILABLE
}

/**
 * BitChord-style native YouTube Music audio streaming player.
 *
 * Uses NewPipeExtractor (with BitChord's patched Android-<13-safe Utils.java, serialised Rhino
 * extraction gate, and `/youtubei/v1/next` short-circuit) to resolve signature-ciphered and
 * `n`-deobfuscated `googlevideo.com` audio URLs, byte-range `probe()`s every candidate before
 * playing, and streams directly in Media3 ExoPlayer via OkHttpDataSource.
 *
 * Zero hidden WebView, accurate 28 Hz position tracking for syllable-synced lyrics, and true
 * cache-clearing Retry.
 */
@OptIn(UnstableApi::class)
class YouTubeFullSongPlayer(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(YouTubePlaybackState())
    val state: StateFlow<YouTubePlaybackState> = _state.asStateFlow()

    private var exoPlayer: ExoPlayer? = null
    private var resolveJob: Job? = null
    private var tickerJob: Job? = null

    private var activeTrack: TrackItem? = null
    private var candidates: List<YouTubeSongMatch> = emptyList()
    private var candidateIndex = 0
    private var autoPlayWhenReady = false
    private var currentStreamUrl: String? = null
    private var failedUrlsForCurrentVideo = mutableSetOf<String>()

    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        val dataSourceFactory = OkHttpDataSource.Factory(mediaClient)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        return ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { player ->
                player.addListener(playerListener)
                exoPlayer = player
            }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val player = exoPlayer ?: return
            val cur = _state.value
            val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: cur.durationMs
            val pos = player.currentPosition.coerceAtLeast(0L)
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    if (autoPlayWhenReady && cur.status != YouTubePlayStatus.RESOLVING) {
                        _state.value = cur.copy(
                            status = YouTubePlayStatus.BUFFERING,
                            positionMs = pos,
                            durationMs = dur,
                        )
                    }
                }
                Player.STATE_READY -> {
                    val isActuallyPlaying = player.isPlaying
                    _state.value = cur.copy(
                        status = if (isActuallyPlaying) YouTubePlayStatus.PLAYING else YouTubePlayStatus.PAUSED,
                        positionMs = pos,
                        durationMs = dur,
                        errorMessage = null,
                    )
                    if (isActuallyPlaying) startTicker() else stopTicker()
                }
                Player.STATE_ENDED -> {
                    stopTicker()
                    autoPlayWhenReady = false
                    _state.value = cur.copy(
                        status = YouTubePlayStatus.PAUSED,
                        positionMs = dur,
                        durationMs = dur,
                    )
                }
                Player.STATE_IDLE -> {
                    stopTicker()
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val player = exoPlayer ?: return
            val cur = _state.value
            if (cur.status == YouTubePlayStatus.RESOLVING || cur.status == YouTubePlayStatus.UNAVAILABLE) return
            val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: cur.durationMs
            val pos = player.currentPosition.coerceAtLeast(0L)
            if (isPlaying) {
                _state.value = cur.copy(
                    status = YouTubePlayStatus.PLAYING,
                    positionMs = pos,
                    durationMs = dur,
                    errorMessage = null,
                )
                startTicker()
            } else if (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_ENDED) {
                stopTicker()
                _state.value = cur.copy(
                    status = YouTubePlayStatus.PAUSED,
                    positionMs = pos,
                    durationMs = dur,
                )
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "ExoPlayer error for ${_state.value.videoId}: ${error.errorCodeName} ${error.message}")
            stopTicker()
            val curVid = _state.value.videoId
            val badUrl = currentStreamUrl
            if (curVid != null) {
                recentStreams.remove(curVid)
                if (badUrl != null) failedUrlsForCurrentVideo.add(badUrl)
            }
            val track = activeTrack
            if (track != null && curVid != null) {
                // Re-resolve trying alternative format / next candidate automatically
                resolveAndPlayFrom(track, startIndex = candidateIndex + 1, autoPlay = autoPlayWhenReady)
            } else {
                markUnavailable("Song is not available on YouTube Music.")
            }
        }
    }

    fun prepare(track: TrackItem, autoPlay: Boolean = false) {
        val cur = _state.value
        if (cur.trackId == track.id && cur.status != YouTubePlayStatus.UNAVAILABLE && currentStreamUrl != null) {
            if (autoPlay && !cur.isPlaying) resume()
            return
        }
        if (cur.trackId == track.id && resolveJob?.isActive == true) {
            autoPlayWhenReady = autoPlayWhenReady || autoPlay
            return
        }

        stopCurrentPlayback(resetTrack = false)
        activeTrack = track
        candidates = emptyList()
        candidateIndex = 0
        failedUrlsForCurrentVideo.clear()
        autoPlayWhenReady = autoPlay
        _state.value = YouTubePlaybackState(
            trackId = track.id,
            status = YouTubePlayStatus.RESOLVING,
            durationMs = track.durationMs,
        )

        resolveJob?.cancel()
        resolveJob = scope.launch {
            val found = YouTubeSongResolver.findSongCandidates(track, forceRefresh = false)
            if (activeTrack?.id != track.id) return@launch
            if (found.isEmpty()) {
                markUnavailable("Song is not available on YouTube Music.")
                return@launch
            }
            candidates = found
            resolveAndPlayFrom(track, startIndex = 0, autoPlay = autoPlayWhenReady)
        }
    }

    /**
     * Clears both search-candidate cache and resolved stream-URL cache for this track, then runs
     * a completely fresh YouTube Music search + NewPipe extraction + probe + playback.
     */
    fun retry(track: TrackItem) {
        val oldIds = candidates.map { it.videoId }
        oldIds.forEach { recentStreams.remove(it) }
        YouTubeSongResolver.clearCacheFor(track)

        stopCurrentPlayback(resetTrack = false)
        activeTrack = track
        candidates = emptyList()
        candidateIndex = 0
        failedUrlsForCurrentVideo.clear()
        autoPlayWhenReady = true
        _state.value = YouTubePlaybackState(
            trackId = track.id,
            status = YouTubePlayStatus.RESOLVING,
            durationMs = track.durationMs,
            errorMessage = null,
        )

        resolveJob?.cancel()
        resolveJob = scope.launch {
            val found = YouTubeSongResolver.findSongCandidates(track, forceRefresh = true)
            if (activeTrack?.id != track.id) return@launch
            if (found.isEmpty()) {
                markUnavailable("Song is not available on YouTube Music.")
                return@launch
            }
            candidates = found
            resolveAndPlayFrom(track, startIndex = 0, autoPlay = true)
        }
    }

    fun toggle(track: TrackItem) {
        val cur = _state.value
        if (cur.trackId == track.id) {
            when (cur.status) {
                YouTubePlayStatus.PLAYING -> pause()
                YouTubePlayStatus.PAUSED -> resume()
                YouTubePlayStatus.UNAVAILABLE -> retry(track)
                YouTubePlayStatus.RESOLVING, YouTubePlayStatus.BUFFERING -> {
                    autoPlayWhenReady = !autoPlayWhenReady
                    if (!autoPlayWhenReady) pause()
                }
                YouTubePlayStatus.IDLE -> prepare(track, autoPlay = true)
            }
        } else {
            prepare(track, autoPlay = true)
        }
    }

    fun resume() {
        val track = activeTrack ?: return
        autoPlayWhenReady = true
        val cur = _state.value
        if (cur.status == YouTubePlayStatus.UNAVAILABLE) {
            retry(track)
            return
        }
        if (currentStreamUrl == null) {
            prepare(track, autoPlay = true)
            return
        }
        mainHandler.post {
            val player = ensurePlayer()
            if (cur.durationMs > 0L && player.currentPosition >= cur.durationMs - 500L) {
                player.seekTo(0L)
            }
            player.playWhenReady = true
            player.play()
        }
    }

    fun pause() {
        autoPlayWhenReady = false
        stopTicker()
        mainHandler.post {
            exoPlayer?.let { player ->
                player.playWhenReady = false
                player.pause()
            }
        }
        val cur = _state.value
        if (cur.status == YouTubePlayStatus.PLAYING || cur.status == YouTubePlayStatus.BUFFERING) {
            _state.value = cur.copy(status = YouTubePlayStatus.PAUSED)
        }
    }

    fun seekTo(positionMs: Long) {
        val maxDur = _state.value.durationMs
        val clamped = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)
        _state.value = _state.value.copy(positionMs = clamped)
        mainHandler.post {
            exoPlayer?.seekTo(clamped)
        }
    }

    fun stop() {
        stopCurrentPlayback(resetTrack = true)
    }

    fun release() {
        stop()
        mainHandler.post {
            exoPlayer?.removeListener(playerListener)
            exoPlayer?.release()
            exoPlayer = null
        }
        scope.cancel()
    }

    private fun stopCurrentPlayback(resetTrack: Boolean) {
        resolveJob?.cancel()
        resolveJob = null
        stopTicker()
        autoPlayWhenReady = false
        currentStreamUrl = null
        mainHandler.post {
            exoPlayer?.let { player ->
                player.playWhenReady = false
                player.stop()
                player.clearMediaItems()
            }
        }
        if (resetTrack) {
            activeTrack = null
            candidates = emptyList()
            candidateIndex = 0
            failedUrlsForCurrentVideo.clear()
            _state.value = YouTubePlaybackState()
        }
    }

    private fun resolveAndPlayFrom(track: TrackItem, startIndex: Int, autoPlay: Boolean) {
        resolveJob?.cancel()
        resolveJob = scope.launch {
            if (startIndex >= candidates.size) {
                markUnavailable("Song is not available on YouTube Music.")
                return@launch
            }

            _state.value = _state.value.copy(
                trackId = track.id,
                status = YouTubePlayStatus.RESOLVING,
                errorMessage = null,
            )

            var lastErrorReason: String? = null
            for (idx in startIndex until candidates.size) {
                if (activeTrack?.id != track.id) return@launch
                candidateIndex = idx
                val match = candidates[idx]
                val resolved = try {
                    resolveVerifiedStream(match.videoId, excludedUrls = failedUrlsForCurrentVideo)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: GeographicRestrictionException) {
                    lastErrorReason = "Song is region-restricted on YouTube Music."
                    Log.w(TAG, "Geo-restricted ${match.videoId}: ${e.message}")
                    null
                } catch (e: AgeRestrictedContentException) {
                    lastErrorReason = "Song is age-restricted on YouTube Music."
                    Log.w(TAG, "Age-restricted ${match.videoId}: ${e.message}")
                    null
                } catch (e: ContentNotAvailableException) {
                    lastErrorReason = "Song is not available on YouTube Music."
                    Log.w(TAG, "Unavailable ${match.videoId}: ${e.message}")
                    null
                } catch (e: Exception) {
                    lastErrorReason = e.message?.takeIf { it.isNotBlank() && it.length < 70 }
                        ?: "Song is not available on YouTube Music."
                    Log.w(TAG, "Resolve failed for ${match.videoId}: ${e.javaClass.simpleName}: ${e.message}")
                    null
                }

                if (resolved != null) {
                    if (activeTrack?.id != track.id) return@launch
                    currentStreamUrl = resolved.url
                    startExoPlayback(track, match, resolved, autoPlay = autoPlay)
                    return@launch
                }
            }

            markUnavailable(lastErrorReason ?: "Song is not available on YouTube Music.")
        }
    }

    private fun startExoPlayback(
        track: TrackItem,
        match: YouTubeSongMatch,
        stream: ResolvedStream,
        autoPlay: Boolean,
    ) {
        val dur = when {
            stream.durationMs > 0L -> stream.durationMs
            match.durationMs > 0L -> match.durationMs
            else -> track.durationMs
        }
        _state.value = _state.value.copy(
            trackId = track.id,
            status = if (autoPlay) YouTubePlayStatus.BUFFERING else YouTubePlayStatus.PAUSED,
            videoId = match.videoId,
            matchedTitle = match.title,
            durationMs = dur,
            positionMs = 0L,
            errorMessage = null,
        )
        mainHandler.post {
            val player = ensurePlayer()
            val mediaItem = MediaItem.Builder()
                .setUri(Uri.parse(stream.url))
                .apply {
                    when {
                        stream.isHls -> setMimeType(MimeTypes.APPLICATION_M3U8)
                        stream.mimeType.isNotBlank() -> setMimeType(stream.mimeType)
                    }
                }
                .build()
            player.setMediaItem(mediaItem)
            player.prepare()
            player.playWhenReady = autoPlay
            if (autoPlay) {
                player.play()
            }
        }
    }

    private fun markUnavailable(message: String) {
        stopTicker()
        autoPlayWhenReady = false
        currentStreamUrl = null
        _state.value = _state.value.copy(
            status = YouTubePlayStatus.UNAVAILABLE,
            errorMessage = message,
        )
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                val player = exoPlayer
                if (player != null && player.isPlaying) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: _state.value.durationMs
                    _state.value = _state.value.copy(
                        status = YouTubePlayStatus.PLAYING,
                        positionMs = pos,
                        durationMs = dur,
                    )
                } else {
                    break
                }
                delay(34L) // ~29 Hz for smooth syllable-level karaoke lyric sweep
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    companion object {
        private const val TAG = "YouTubeFullSongPlayer"
        private const val NEXT_ENDPOINT = "/youtubei/v1/next"
        // Padded empty envelope (> 50 chars) so NewPipe skips the slow 7-12s unused /next call (matches BitChord).
        private const val EMPTY_NEXT_RESPONSE =
            """{"responseContext":{},"contents":{},"currentVideoEndpoint":{},"trackingParams":""}"""
        private const val CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"

        private const val EXTRACTOR_TIMEOUT_SECONDS = 8L
        private const val PING_INTERVAL_SECONDS = 5L
        private const val PROBE_TIMEOUT_SECONDS = 6L
        private const val AUTH_BOUNDARY_BYTES = 1024L * 1024L
        private const val PROBE_READ_BYTES = 16L * 1024L
        private const val URL_TTL_MS = 20L * 60L * 1000L
        private const val MAX_REMEMBERED = 32
        private const val EXTRACTION_ATTEMPTS = 2
        private const val EXTRACTION_RETRY_MS = 900L

        private val extractionGate = Mutex()
        @Volatile
        private var newPipeInitialized = false

        private val recentStreams = ConcurrentHashMap<String, ResolvedStream>()

        private data class ResolvedStream(
            val url: String,
            val mimeType: String,
            val kbps: Int,
            val durationMs: Long,
            val isHls: Boolean,
            val cachedAtMs: Long,
        )

        private val extractorClient: OkHttpClient by lazy {
            NetworkClient.http.newBuilder()
                .connectionPool(ConnectionPool(4, 30, TimeUnit.SECONDS))
                .pingInterval(PING_INTERVAL_SECONDS, TimeUnit.SECONDS)
                .callTimeout(EXTRACTOR_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .followRedirects(true)
                .retryOnConnectionFailure(true)
                .build()
        }

        private val proberClient: OkHttpClient by lazy {
            NetworkClient.http.newBuilder()
                .callTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }

        private val mediaClient: OkHttpClient by lazy {
            NetworkClient.http.newBuilder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .retryOnConnectionFailure(true)
                .addInterceptor { chain ->
                    val orig = chain.request()
                    val urlStr = orig.url.toString()
                    val builder = orig.newBuilder()
                    mediaHeadersFor(urlStr).forEach { (k, v) ->
                        builder.header(k, v)
                    }
                    chain.proceed(builder.build())
                }
                .build()
        }

        private class OkHttpNewPipeDownloader : Downloader() {
            override fun execute(request: Request): Response {
                if (NEXT_ENDPOINT in request.url()) {
                    return Response(200, "OK", emptyMap(), EMPTY_NEXT_RESPONSE, request.url())
                }
                val builder = okhttp3.Request.Builder()
                    .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
                    .url(request.url())

                var hasUserAgent = false
                request.headers().forEach { (name, values) ->
                    if (name.equals("User-Agent", ignoreCase = true) && values.isNotEmpty()) {
                        hasUserAgent = true
                    }
                    when {
                        values.size > 1 -> {
                            builder.removeHeader(name)
                            values.forEach { builder.addHeader(name, it) }
                        }
                        values.size == 1 -> builder.header(name, values[0])
                    }
                }
                if (!hasUserAgent) {
                    builder.header("User-Agent", CHROME_UA)
                }

                extractorClient.newCall(builder.build()).execute().use { response ->
                    if (response.code == 429) {
                        throw ReCaptchaException("reCaptcha Challenge requested", request.url())
                    }
                    return Response(
                        response.code,
                        response.message,
                        response.headers.toMultimap(),
                        response.body?.string(),
                        response.request.url.toString(),
                    )
                }
            }
        }

        fun ensureNewPipeInitialized() {
            if (!newPipeInitialized) {
                synchronized(this) {
                    if (!newPipeInitialized) {
                        NewPipe.init(OkHttpNewPipeDownloader())
                        newPipeInitialized = true
                    }
                }
            }
        }

        /**
         * Matches BitChord's PlayerClient.forStreamUrl(url): googlevideo bakes `c=`/`cver=` into
         * each minted stream URL and throttles/403s requests whose headers don't match that client.
         */
        private fun mediaHeadersFor(url: String): Map<String, String> {
            val parsed = url.toHttpUrlOrNull() ?: return mapOf("User-Agent" to IOS_UA)
            val name = parsed.queryParameter("c")?.uppercase(java.util.Locale.ROOT).orEmpty()
            return when {
                name == "VISIONOS" -> {
                    val visionUa = runCatching {
                        org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
                            .getVisionOsUserAgent(NewPipe.getPreferredLocalization())
                    }.getOrNull()?.takeIf { it.isNotBlank() } ?: IOS_UA
                    mapOf("User-Agent" to visionUa)
                }
                name.startsWith("IOS") -> mapOf("User-Agent" to IOS_UA)
                name == "ANDROID_VR" -> {
                    val ver = parsed.queryParameter("cver")
                    val ua = if (ver == "1.43.32") ANDROID_VR_LEGACY_UA else ANDROID_VR_UA
                    mapOf("User-Agent" to ua)
                }
                name == "ANDROID_MUSIC" -> mapOf("User-Agent" to ANDROID_MUSIC_UA)
                name.startsWith("ANDROID") -> mapOf("User-Agent" to ANDROID_UA)
                name == "WEB_REMIX" -> mapOf(
                    "User-Agent" to CHROME_UA,
                    "Origin" to "https://music.youtube.com",
                    "Referer" to "https://music.youtube.com/",
                )
                name.startsWith("WEB") || name == "MWEB" -> mapOf(
                    "User-Agent" to CHROME_UA,
                    "Origin" to "https://www.youtube.com",
                    "Referer" to "https://www.youtube.com/",
                )
                name.startsWith("TVHTML5") -> mapOf(
                    "User-Agent" to TV_UA,
                    "Origin" to "https://www.youtube.com",
                    "Referer" to "https://www.youtube.com/",
                )
                else -> mapOf("User-Agent" to IOS_UA)
            }
        }

        private fun rangeBytesFor(url: String): Long {
            val parsed = url.toHttpUrlOrNull() ?: return Long.MAX_VALUE
            if (!parsed.host.endsWith("googlevideo.com")) return Long.MAX_VALUE
            val name = parsed.queryParameter("c")?.uppercase(java.util.Locale.ROOT)
            return if (name == "ANDROID_VR" || name?.startsWith("TVHTML5_SIMPLY") == true) {
                512L * 1024L
            } else {
                1024L * 1024L
            }
        }

        private const val IOS_UA =
            "com.google.ios.youtube/21.26.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
        private const val ANDROID_UA =
            "com.google.android.youtube/21.26.364 (Linux; U; Android 15; en_US; Pixel 9 Pro; Build/AP4A.250205.002; Cronet/132.0.6834.79) gzip"
        private const val ANDROID_MUSIC_UA =
            "com.google.android.apps.youtube.music/8.39.42 (Linux; U; Android 15; en_US; Pixel 9 Pro; Build/AP4A.250205.002) gzip"
        private const val ANDROID_VR_UA =
            "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        private const val ANDROID_VR_LEGACY_UA =
            "com.google.android.apps.youtube.vr.oculus/1.43.32 (Linux; U; Android 12; en_US; Quest 3; Build/SQ3A.220605.009.A1; Cronet/107.0.5284.2)"
        private const val TV_UA =
            "Mozilla/5.0(SMART-TV; Linux; Tizen 4.0.0.2) AppleWebkit/605.1.15 (KHTML, like Gecko) SamsungBrowser/9.2 TV Safari/605.1.15"

        private fun isLiveUrl(url: String): Boolean {
            val parsed = url.toHttpUrlOrNull() ?: return false
            return parsed.queryParameter("live") == "1" ||
                parsed.queryParameter("source") == "yt_live_broadcast"
        }

        private fun rankAudioStreams(streams: List<AudioStream>): List<AudioStream> {
            val progressive = streams.filter {
                !it.content.isNullOrBlank() &&
                    it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                    !isLiveUrl(it.content)
            }
            val pool = progressive.ifEmpty {
                streams.filter { !it.content.isNullOrBlank() && !isLiveUrl(it.content) }
            }
            return pool.sortedWith(
                compareByDescending<AudioStream> { it.format == MediaFormat.M4A }
                    .thenByDescending { it.format == MediaFormat.WEBMA_OPUS }
                    .thenByDescending {
                        // Sweet spot: highest quality up to ~200 kbps first, avoiding oversized outliers
                        if (it.averageBitrate in 96..256) it.averageBitrate else it.averageBitrate / 2
                    }
            )
        }

        private fun probeAudioUrl(url: String): Boolean {
            val parsed = url.toHttpUrlOrNull() ?: return false
            val length = parsed.queryParameter("clen")?.toLongOrNull()
            val start = if (length != null && length > AUTH_BOUNDARY_BYTES + PROBE_READ_BYTES) {
                AUTH_BOUNDARY_BYTES
            } else {
                0L
            }
            val window = rangeBytesFor(url)
            val range = when {
                window != Long.MAX_VALUE -> "bytes=$start-${minOf(start + window, length ?: Long.MAX_VALUE) - 1}"
                length != null -> "bytes=$start-${length - 1}"
                else -> "bytes=$start-"
            }
            val builder = okhttp3.Request.Builder()
                .url(url)
                .header("Range", range)
            mediaHeadersFor(url).forEach { (k, v) -> builder.header(k, v) }
            return try {
                proberClient.newCall(builder.build()).execute().use { resp ->
                    val contentType = resp.header("Content-Type").orEmpty()
                    if (resp.code !in 200..299 && resp.code != 416) {
                        Log.w(TAG, "probe HTTP ${resp.code} c=${parsed.queryParameter("c")} type=$contentType itag=${parsed.queryParameter("itag")}")
                        return false
                    }
                    if (!contentType.startsWith("audio/") && !contentType.contains("octet-stream")) {
                        Log.w(TAG, "probe unexpected content-type: $contentType")
                        return false
                    }
                    resp.body?.source()?.request(PROBE_READ_BYTES) == true
                }
            } catch (e: Exception) {
                Log.w(TAG, "probe error: ${e.message}")
                false
            }
        }

        private suspend fun resolveVerifiedStream(
            videoId: String,
            excludedUrls: Set<String> = emptySet(),
        ): ResolvedStream? {
            ensureNewPipeInitialized()
            val now = System.currentTimeMillis()
            recentStreams[videoId]?.let { cached ->
                if (now - cached.cachedAtMs < URL_TTL_MS && cached.url !in excludedUrls) {
                    return cached
                } else {
                    recentStreams.remove(videoId)
                }
            }

            var lastFailure: Exception? = null
            repeat(EXTRACTION_ATTEMPTS) { attempt ->
                if (attempt > 0) delay(EXTRACTION_RETRY_MS * attempt)
                try {
                    val result = extractionGate.withLock {
                        withContext(Dispatchers.IO) {
                            val extractor = ServiceList.YouTube.getStreamExtractor(
                                "https://www.youtube.com/watch?v=$videoId",
                            )
                            extractor.fetchPage()
                            val durMs = if (extractor.length > 0L) extractor.length * 1000L else 0L

                            // 1. Progressive / direct audio streams — probe each in ranked order until one serves bytes
                            val ranked = rankAudioStreams(extractor.audioStreams)
                            for (stream in ranked) {
                                val url = stream.content ?: continue
                                if (url in excludedUrls) continue
                                if (probeAudioUrl(url)) {
                                    Log.d(TAG, "Picked ${stream.format?.name} @ ${stream.averageBitrate}kbps for $videoId")
                                    return@withContext ResolvedStream(
                                        url = url,
                                        mimeType = stream.format?.mimeType.orEmpty(),
                                        kbps = stream.averageBitrate,
                                        durationMs = durMs,
                                        isHls = stream.deliveryMethod == DeliveryMethod.HLS,
                                        cachedAtMs = System.currentTimeMillis(),
                                    )
                                }
                            }

                            // 2. Fallback: HLS manifest if available (live/special broadcasts)
                            val isLive = extractor.streamType == StreamType.LIVE_STREAM ||
                                extractor.streamType == StreamType.AUDIO_LIVE_STREAM
                            val hls = extractor.hlsUrl.orEmpty()
                            if (hls.isNotBlank() && hls !in excludedUrls && (isLive || ranked.isEmpty())) {
                                return@withContext ResolvedStream(
                                    url = hls,
                                    mimeType = MimeTypes.APPLICATION_M3U8,
                                    kbps = 0,
                                    durationMs = durMs,
                                    isHls = true,
                                    cachedAtMs = System.currentTimeMillis(),
                                )
                            }

                            null
                        }
                    }
                    if (result != null) {
                        rememberStream(videoId, result)
                        return result
                    }
                    return null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: LinkageError) {
                    throw IOException("Extractor cannot run on this device: $e", e)
                } catch (e: ContentNotAvailableException) {
                    throw e
                } catch (e: Exception) {
                    lastFailure = e
                    Log.w(TAG, "NewPipe attempt ${attempt + 1} failed for $videoId: ${e.javaClass.simpleName}: ${e.message}")
                }
            }
            throw lastFailure ?: IOException("No playable audio streams found")
        }

        private fun rememberStream(videoId: String, stream: ResolvedStream) {
            if (recentStreams.size >= MAX_REMEMBERED) {
                val cutoff = System.currentTimeMillis() - URL_TTL_MS
                recentStreams.entries.removeAll { it.value.cachedAtMs < cutoff }
                if (recentStreams.size >= MAX_REMEMBERED) recentStreams.clear()
            }
            recentStreams[videoId] = stream
        }
    }
}
