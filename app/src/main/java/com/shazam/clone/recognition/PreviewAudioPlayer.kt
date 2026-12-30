package com.shazam.clone.recognition

import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackState(
    val trackId: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
)

class PreviewAudioPlayer {
    private var mediaPlayer: MediaPlayer? = null
    private var tickerJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    fun toggle(trackId: String, previewUrl: String) {
        if (previewUrl.isBlank()) return
        val current = _state.value
        if (current.trackId == trackId && mediaPlayer != null) {
            if (current.isPlaying) {
                pause()
            } else {
                resume()
            }
            return
        }
        play(trackId, previewUrl)
    }

    fun play(trackId: String, previewUrl: String) {
        if (previewUrl.isBlank()) return
        stop()
        _state.value = PlaybackState(trackId = trackId, isBuffering = true)
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(previewUrl)
                setOnPreparedListener { player ->
                    player.start()
                    _state.value = PlaybackState(
                        trackId = trackId,
                        isPlaying = true,
                        isBuffering = false,
                        positionMs = 0L,
                        durationMs = player.duration.toLong().coerceAtLeast(0L),
                    )
                    startTicker(trackId)
                }
                setOnCompletionListener {
                    tickerJob?.cancel()
                    _state.value = _state.value.copy(isPlaying = false, positionMs = _state.value.durationMs)
                }
                setOnErrorListener { _, _, _ ->
                    stop()
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
        } catch (_: Exception) {
            stop()
        }
    }

    fun pause() {
        runCatching { mediaPlayer?.pause() }
        tickerJob?.cancel()
        _state.value = _state.value.copy(isPlaying = false)
    }

    fun resume() {
        val mp = mediaPlayer ?: return
        runCatching {
            if (_state.value.durationMs > 0 && _state.value.positionMs >= _state.value.durationMs - 200) {
                mp.seekTo(0)
            }
            mp.start()
            _state.value = _state.value.copy(isPlaying = true)
            _state.value.trackId?.let { startTicker(it) }
        }
    }

    fun seekTo(positionMs: Long) {
        val mp = mediaPlayer ?: return
        val clamped = positionMs.coerceIn(0L, _state.value.durationMs.coerceAtLeast(0L))
        runCatching { mp.seekTo(clamped.toInt()) }
        _state.value = _state.value.copy(positionMs = clamped)
    }

    fun stop() {
        tickerJob?.cancel()
        tickerJob = null
        mediaPlayer?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        mediaPlayer = null
        _state.value = PlaybackState()
    }

    private fun startTicker(trackId: String) {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer ?: break
                if (mp.isPlaying) {
                    _state.value = _state.value.copy(
                        trackId = trackId,
                        isPlaying = true,
                        positionMs = mp.currentPosition.toLong().coerceAtLeast(0L),
                        durationMs = mp.duration.toLong().coerceAtLeast(_state.value.durationMs),
                    )
                }
                delay(45L) // ~22 Hz updates for silky word-by-word karaoke highlight
            }
        }
    }
}
