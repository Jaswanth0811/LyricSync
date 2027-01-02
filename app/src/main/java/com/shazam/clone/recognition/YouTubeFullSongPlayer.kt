package com.shazam.clone.recognition

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.shazam.clone.model.TrackItem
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
 * In-app full-song player backed strictly by YouTube Music / YouTube via the official
 * YouTube IFrame Player API inside a tiny attached WebView.
 *
 * - Automatically falls back across up to 5 ranked song candidates if a video disables embedding.
 * - Reports UNAVAILABLE cleanly when no playable YouTube song exists (never substitutes 30s previews).
 * - Smoothly interpolates position at ~28 Hz between JS polls for crisp syllable karaoke sweep.
 */
class YouTubeFullSongPlayer {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(YouTubePlaybackState())
    val state: StateFlow<YouTubePlaybackState> = _state.asStateFlow()

    private var webView: WebView? = null
    private var bridgeReady = false
    private var resolveJob: Job? = null
    private var tickerJob: Job? = null
    private var watchdogJob: Job? = null

    private var activeTrack: TrackItem? = null
    private var candidates: List<YouTubeSongMatch> = emptyList()
    private var candidateIndex = 0
    private var autoPlayWhenReady = false
    private var pendingCommand: String? = null

    private var lastBridgePosMs = 0L
    private var lastBridgeElapsedMs = 0L

    fun prepare(track: TrackItem, autoPlay: Boolean = false) {
        if (_state.value.trackId == track.id && candidates.isNotEmpty() && _state.value.status != YouTubePlayStatus.UNAVAILABLE) {
            if (autoPlay && !_state.value.isPlaying) {
                resume()
            }
            return
        }

        stopCurrentPlayback(resetTrack = false)
        activeTrack = track
        candidates = emptyList()
        candidateIndex = 0
        autoPlayWhenReady = autoPlay
        _state.value = YouTubePlaybackState(
            trackId = track.id,
            status = YouTubePlayStatus.RESOLVING,
            durationMs = track.durationMs,
        )

        resolveJob?.cancel()
        resolveJob = scope.launch {
            val found = YouTubeSongResolver.findSongCandidates(track)
            if (activeTrack?.id != track.id) return@launch
            if (found.isEmpty()) {
                markUnavailable("Song is not available on YouTube Music.")
                return@launch
            }
            candidates = found
            candidateIndex = 0
            loadCurrentCandidate(autoPlay = autoPlayWhenReady)
        }
    }

    fun toggle(track: TrackItem) {
        val cur = _state.value
        if (cur.trackId == track.id) {
            when (cur.status) {
                YouTubePlayStatus.PLAYING -> pause()
                YouTubePlayStatus.PAUSED -> resume()
                YouTubePlayStatus.UNAVAILABLE -> prepare(track, autoPlay = true)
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
        if (candidates.isEmpty()) {
            prepare(track, autoPlay = true)
            return
        }
        val cur = _state.value
        if (cur.status == YouTubePlayStatus.UNAVAILABLE) {
            prepare(track, autoPlay = true)
            return
        }
        if (cur.durationMs > 0L && cur.positionMs >= cur.durationMs - 500L) {
            seekTo(0L)
        }
        evalJs("if(window.lsPlay) lsPlay();")
        _state.value = cur.copy(status = YouTubePlayStatus.BUFFERING)
        startWatchdog(candidateIndex)
    }

    fun pause() {
        autoPlayWhenReady = false
        watchdogJob?.cancel()
        evalJs("if(window.lsPause) lsPause();")
        val cur = _state.value
        if (cur.status == YouTubePlayStatus.PLAYING || cur.status == YouTubePlayStatus.BUFFERING) {
            _state.value = cur.copy(status = YouTubePlayStatus.PAUSED)
        }
        tickerJob?.cancel()
    }

    fun seekTo(positionMs: Long) {
        val maxDur = _state.value.durationMs
        val clamped = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)
        lastBridgePosMs = clamped
        lastBridgeElapsedMs = SystemClock.elapsedRealtime()
        _state.value = _state.value.copy(positionMs = clamped)
        val sec = clamped / 1000.0
        evalJs("if(window.lsSeek) lsSeek($sec);")
    }

    fun stop() {
        stopCurrentPlayback(resetTrack = true)
    }

    private fun stopCurrentPlayback(resetTrack: Boolean) {
        resolveJob?.cancel()
        resolveJob = null
        tickerJob?.cancel()
        tickerJob = null
        watchdogJob?.cancel()
        watchdogJob = null
        autoPlayWhenReady = false
        evalJs("if(window.lsStop) lsStop();")
        if (resetTrack) {
            activeTrack = null
            candidates = emptyList()
            candidateIndex = 0
            _state.value = YouTubePlaybackState()
        }
    }

    private fun loadCurrentCandidate(autoPlay: Boolean) {
        val track = activeTrack ?: return
        val match = candidates.getOrNull(candidateIndex)
        if (match == null) {
            markUnavailable("Song is not available on YouTube Music.")
            return
        }
        lastBridgePosMs = 0L
        lastBridgeElapsedMs = SystemClock.elapsedRealtime()
        _state.value = _state.value.copy(
            trackId = track.id,
            status = if (autoPlay) YouTubePlayStatus.BUFFERING else YouTubePlayStatus.PAUSED,
            videoId = match.videoId,
            matchedTitle = match.title,
            durationMs = if (match.durationMs > 0L) match.durationMs else track.durationMs,
            positionMs = 0L,
            errorMessage = null,
        )
        val js = "if(window.lsLoad) lsLoad('${match.videoId}', ${if (autoPlay) "true" else "false"});"
        if (bridgeReady && webView != null) {
            evalJs(js)
        } else {
            pendingCommand = js
        }
        if (autoPlay) startWatchdog(candidateIndex)
    }

    private fun tryNextCandidateOrFail(reason: String) {
        watchdogJob?.cancel()
        tickerJob?.cancel()
        val nextIdx = candidateIndex + 1
        if (nextIdx < candidates.size && activeTrack != null) {
            candidateIndex = nextIdx
            loadCurrentCandidate(autoPlay = autoPlayWhenReady)
        } else {
            markUnavailable(reason)
        }
    }

    private fun markUnavailable(message: String) {
        watchdogJob?.cancel()
        tickerJob?.cancel()
        autoPlayWhenReady = false
        _state.value = _state.value.copy(
            status = YouTubePlayStatus.UNAVAILABLE,
            errorMessage = message,
        )
    }

    private fun startWatchdog(expectedIdx: Int) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            delay(11_000L)
            if (candidateIndex == expectedIdx && _state.value.status == YouTubePlayStatus.BUFFERING && autoPlayWhenReady) {
                tryNextCandidateOrFail("Song is not available on YouTube Music.")
            }
        }
    }

    private fun startInterpolationTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val cur = _state.value
                if (cur.status == YouTubePlayStatus.PLAYING) {
                    val delta = (SystemClock.elapsedRealtime() - lastBridgeElapsedMs).coerceIn(0L, 1200L)
                    val est = (lastBridgePosMs + delta).let { p ->
                        if (cur.durationMs > 0L) p.coerceAtMost(cur.durationMs) else p
                    }
                    _state.value = cur.copy(positionMs = est)
                } else {
                    break
                }
                delay(36L)
            }
        }
    }

    private fun evalJs(script: String) {
        mainHandler.post {
            val wv = webView ?: return@post
            runCatching { wv.evaluateJavascript(script, null) }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun attachWebView(wv: WebView) {
        if (webView === wv) return
        webView = wv
        bridgeReady = false

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
        }
        wv.webChromeClient = WebChromeClient()
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val host = request?.url?.host.orEmpty()
                return !host.contains("youtube.com") && !host.contains("youtube-nocookie.com") && !host.contains("googlevideo.com")
            }
        }
        wv.addJavascriptInterface(JsBridge(), "AndroidBridge")
        wv.loadDataWithBaseURL(
            "https://www.youtube.com",
            EMBED_HTML,
            "text/html",
            "UTF-8",
            null,
        )
    }

    fun detachWebView() {
        webView = null
        bridgeReady = false
    }

    fun release() {
        stop()
        mainHandler.post {
            webView?.destroy()
            webView = null
        }
        scope.cancel()
    }

    private inner class JsBridge {
        @JavascriptInterface
        fun onReady() {
            mainHandler.post {
                bridgeReady = true
                pendingCommand?.let {
                    evalJs(it)
                    pendingCommand = null
                }
            }
        }

        @JavascriptInterface
        fun onState(code: Int, posSec: Double, durSec: Double) {
            mainHandler.post {
                val posMs = (posSec * 1000.0).toLong().coerceAtLeast(0L)
                val durMs = (durSec * 1000.0).toLong().coerceAtLeast(0L)
                val cur = _state.value
                lastBridgePosMs = posMs
                lastBridgeElapsedMs = SystemClock.elapsedRealtime()
                val nextDur = if (durMs > 0L) durMs else cur.durationMs

                when (code) {
                    1 -> { // PLAYING
                        watchdogJob?.cancel()
                        _state.value = cur.copy(
                            status = YouTubePlayStatus.PLAYING,
                            positionMs = posMs,
                            durationMs = nextDur,
                            errorMessage = null,
                        )
                        startInterpolationTicker()
                    }
                    2 -> { // PAUSED
                        watchdogJob?.cancel()
                        tickerJob?.cancel()
                        _state.value = cur.copy(
                            status = YouTubePlayStatus.PAUSED,
                            positionMs = posMs,
                            durationMs = nextDur,
                        )
                    }
                    3 -> { // BUFFERING
                        if (autoPlayWhenReady) {
                            _state.value = cur.copy(
                                status = YouTubePlayStatus.BUFFERING,
                                positionMs = posMs,
                                durationMs = nextDur,
                            )
                        }
                    }
                    0 -> { // ENDED
                        watchdogJob?.cancel()
                        tickerJob?.cancel()
                        autoPlayWhenReady = false
                        _state.value = cur.copy(
                            status = YouTubePlayStatus.PAUSED,
                            positionMs = nextDur,
                            durationMs = nextDur,
                        )
                    }
                }
            }
        }

        @JavascriptInterface
        fun onTime(posSec: Double, durSec: Double) {
            mainHandler.post {
                val posMs = (posSec * 1000.0).toLong().coerceAtLeast(0L)
                val durMs = (durSec * 1000.0).toLong().coerceAtLeast(0L)
                val cur = _state.value
                lastBridgePosMs = posMs
                lastBridgeElapsedMs = SystemClock.elapsedRealtime()
                val nextDur = if (durMs > 0L) durMs else cur.durationMs
                if (cur.status == YouTubePlayStatus.PLAYING) {
                    _state.value = cur.copy(positionMs = posMs, durationMs = nextDur)
                } else if (nextDur > 0L && cur.durationMs == 0L) {
                    _state.value = cur.copy(durationMs = nextDur)
                }
            }
        }

        @JavascriptInterface
        fun onError(code: Int) {
            mainHandler.post {
                // Codes 2 (invalid param), 5 (HTML5), 100 (not found), 101/150/153 (embed disabled)
                tryNextCandidateOrFail("Song is not available on YouTube Music.")
            }
        }
    }

    companion object {
        private const val EMBED_HTML = """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width,initial-scale=1.0">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#p{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden;}</style>
</head>
<body>
<div id="p"></div>
<script>
var player = null;
var ready = false;
var pendingLoad = null;
var tickTimer = null;

function notifyReady() {
  if (window.AndroidBridge && window.AndroidBridge.onReady) window.AndroidBridge.onReady();
}

function startTick() {
  if (tickTimer) return;
  tickTimer = setInterval(function() {
    if (!player || typeof player.getCurrentTime !== 'function') return;
    try {
      var t = player.getCurrentTime() || 0;
      var d = player.getDuration() || 0;
      if (window.AndroidBridge && window.AndroidBridge.onTime) window.AndroidBridge.onTime(t, d);
    } catch (e) {}
  }, 220);
}

function stopTick() {
  if (tickTimer) { clearInterval(tickTimer); tickTimer = null; }
}

function onYouTubeIframeAPIReady() {
  player = new YT.Player('p', {
    height: '100%',
    width: '100%',
    playerVars: {
      autoplay: 0,
      controls: 0,
      disablekb: 1,
      fs: 0,
      iv_load_policy: 3,
      modestbranding: 1,
      playsinline: 1,
      rel: 0,
      origin: 'https://www.youtube.com',
      widget_referrer: 'https://www.youtube.com'
    },
    events: {
      onReady: function() {
        ready = true;
        if (pendingLoad) {
          var args = pendingLoad;
          pendingLoad = null;
          window.lsLoad(args.id, args.play);
        }
        notifyReady();
      },
      onStateChange: function(e) {
        var t = 0, d = 0;
        try { t = player.getCurrentTime() || 0; d = player.getDuration() || 0; } catch(err){}
        if (e.data === 1) startTick(); else stopTick();
        if (window.AndroidBridge && window.AndroidBridge.onState) window.AndroidBridge.onState(e.data, t, d);
      },
      onError: function(e) {
        stopTick();
        if (window.AndroidBridge && window.AndroidBridge.onError) window.AndroidBridge.onError(e.data);
      }
    }
  });
}

window.lsLoad = function(videoId, shouldPlay) {
  if (!ready || !player) { pendingLoad = {id: videoId, play: shouldPlay}; return; }
  try {
    if (shouldPlay) {
      player.loadVideoById({videoId: videoId, startSeconds: 0});
    } else {
      player.cueVideoById({videoId: videoId, startSeconds: 0});
    }
  } catch (e) {
    if (window.AndroidBridge && window.AndroidBridge.onError) window.AndroidBridge.onError(5);
  }
};
window.lsPlay = function() { try { if (ready && player) player.playVideo(); } catch(e){} };
window.lsPause = function() { try { if (ready && player) player.pauseVideo(); } catch(e){} stopTick(); };
window.lsStop = function() { try { if (ready && player) player.stopVideo(); } catch(e){} stopTick(); };
window.lsSeek = function(sec) { try { if (ready && player) player.seekTo(sec, true); } catch(e){} };

var tag = document.createElement('script');
tag.src = 'https://www.youtube.com/iframe_api';
document.head.appendChild(tag);
</script>
</body>
</html>
"""
    }
}

/**
 * Keeps the tiny official YouTube IFrame WebView attached inside the UI hierarchy so Android
 * Chromium never suspends audio playback or JavaScript timers.
 */
@Composable
fun YouTubeAudioHost(player: YouTubeFullSongPlayer) {
    AndroidView(
        factory = { context ->
            WebView(context).also { player.attachWebView(it) }
        },
        modifier = Modifier
            .size(1.dp)
            .alpha(0.01f),
    )
}
