package com.shazam.clone.recognition

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import com.shazam.clone.data.CatalogRepository
import com.shazam.clone.data.NetworkClient
import com.shazam.clone.model.RecognitionEngine
import com.shazam.clone.model.TrackItem
import io.github.hitenpatel.songprint.Pcm
import io.github.hitenpatel.songprint.RecognitionClient
import io.github.hitenpatel.songprint.SignatureGenerator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

sealed class RecognitionOutcome {
    data class Matched(val track: TrackItem) : RecognitionOutcome()
    data object NoMatch : RecognitionOutcome()
    data class Error(val message: String) : RecognitionOutcome()
}

class AudioRecognitionEngine {

    private val shazamClient = RecognitionClient(
        endpoint = "https://amp.shazam.com/discovery/v5/en/IN/android/-/tag",
        connectTimeoutMs = 10_000,
        readTimeoutMs = 10_000,
    )

    @SuppressLint("MissingPermission")
    suspend fun listenAndRecognize(
        engine: RecognitionEngine,
        auddApiToken: String,
        onAmplitude: (Float) -> Unit,
        onPhase: (String) -> Unit,
        maxSeconds: Int = 11,
        isResync: Boolean = false,
    ): RecognitionOutcome = withContext(Dispatchers.IO) {
        val sampleRate = 16_000
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, encoding)
        if (minBuf <= 0) {
            return@withContext RecognitionOutcome.Error("Microphone unavailable on this device.")
        }

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                channelConfig,
                encoding,
                maxOf(minBuf * 4, sampleRate * 2),
            )
        } catch (e: Exception) {
            return@withContext RecognitionOutcome.Error(e.message ?: "Failed to initialize microphone.")
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return@withContext RecognitionOutcome.Error("Could not access microphone.")
        }

        val pcmOut = ByteArrayOutputStream()
        val readBuffer = ByteArray(maxOf(minBuf, 2048))
        val targetBytesForAttempt1 = sampleRate * 2 * (if (isResync) 3 else 4)
        val targetBytesForAttempt2 = sampleRate * 2 * (if (isResync) 5 else 7)
        val targetBytesMax = sampleRate * 2 * maxSeconds
        var attempted1 = false
        var attempted2 = false

        try {
            recorder.startRecording()
            val recordingStartElapsedMs = SystemClock.elapsedRealtime()
            onPhase("Listening for music")

            while (currentCoroutineContext().isActive && pcmOut.size() < targetBytesMax) {
                val read = recorder.read(readBuffer, 0, readBuffer.size)
                if (read > 0) {
                    pcmOut.write(readBuffer, 0, read)
                    onAmplitude(computeNormalizedRms(readBuffer, read))
                } else if (read < 0) {
                    return@withContext RecognitionOutcome.Error("Audio recording interrupted.")
                }

                // Progressive identification: check at 4s, 7s, and 11s
                if (engine == RecognitionEngine.SHAZAM_FREE) {
                    if (!attempted1 && pcmOut.size() >= targetBytesForAttempt1) {
                        attempted1 = true
                        onPhase("Searching...")
                        val outcome = recognizeWithShazam(pcmOut.toByteArray(), sampleRate, recordingStartElapsedMs)
                        if (outcome is RecognitionOutcome.Matched) return@withContext outcome
                        onPhase("Still listening...")
                    } else if (!attempted2 && pcmOut.size() >= targetBytesForAttempt2) {
                        attempted2 = true
                        onPhase("Expanding search...")
                        val outcome = recognizeWithShazam(pcmOut.toByteArray(), sampleRate, recordingStartElapsedMs)
                        if (outcome is RecognitionOutcome.Matched) return@withContext outcome
                        onPhase("Last chance...")
                    }
                }
            }

            if (!currentCoroutineContext().isActive) {
                throw CancellationException("Listening cancelled")
            }

            onPhase("Identifying...")
            val finalBytes = pcmOut.toByteArray()
            return@withContext when (engine) {
                RecognitionEngine.SHAZAM_FREE -> recognizeWithShazam(finalBytes, sampleRate, recordingStartElapsedMs)
                RecognitionEngine.AUDD_API -> recognizeWithAudD(finalBytes, sampleRate, auddApiToken)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RecognitionOutcome.Error(e.message ?: "Recognition failed.")
        } finally {
            onAmplitude(0f)
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }
    }

    private suspend fun recognizeWithShazam(
        pcmBytes: ByteArray,
        sampleRate: Int,
        recordingStartElapsedMs: Long,
    ): RecognitionOutcome {
        return try {
            val samples = Pcm.bytesToShorts(pcmBytes)
            val mono16k = if (sampleRate == 16_000) samples else Pcm.resampleToMono16k(samples, sampleRate, 1)
            // Anchor the exact wall-clock instant corresponding to window[0]
            val windowSize = minOf(mono16k.size, 16_000 * 6)
            val startIndex = mono16k.size - windowSize
            val window = if (startIndex > 0) {
                mono16k.copyOfRange(startIndex, mono16k.size)
            } else {
                mono16k
            }
            val windowStartOffsetMs = (startIndex * 1000L) / 16_000L
            val windowStartElapsedMs = recordingStartElapsedMs + windowStartOffsetMs
            val signature = SignatureGenerator().generateSignature(window)
            val rawJson = shazamClient.recognise(signature, window.size)
                ?: return RecognitionOutcome.Error("Recognition server returned no response. Check your connection.")
            parseShazamResponse(rawJson, windowStartElapsedMs)
        } catch (e: Exception) {
            RecognitionOutcome.Error(e.message ?: "Signature matching failed.")
        }
    }

    private suspend fun parseShazamResponse(json: String, windowStartElapsedMs: Long): RecognitionOutcome {
        val root = runCatching { JSONObject(json) }.getOrNull()
            ?: return RecognitionOutcome.NoMatch
        val matches = root.optJSONArray("matches")
        if (matches == null || matches.length() == 0) {
            return RecognitionOutcome.NoMatch
        }
        val trackObj = root.optJSONObject("track") ?: return RecognitionOutcome.NoMatch
        val title = trackObj.optString("title")
        val artist = trackObj.optString("subtitle")
        if (title.isBlank()) return RecognitionOutcome.NoMatch

        val images = trackObj.optJSONObject("images")
        val artwork = images?.optString("coverarthq").orEmpty()
            .ifBlank { images?.optString("coverart").orEmpty() }
            .ifBlank { images?.optString("background").orEmpty() }

        val shareHref = trackObj.optJSONObject("share")?.optString("href").orEmpty()
        val isrc = trackObj.optString("isrc")
        val genre = trackObj.optJSONObject("genres")?.optString("primary").orEmpty()
        val offset = matches.optJSONObject(0)?.optDouble("offset", 0.0) ?: 0.0

        // Pull album, label, release date & preview URL from track sections / hub
        var album = ""
        var releaseDate = ""
        val sections = trackObj.optJSONArray("sections")
        if (sections != null) {
            for (i in 0 until sections.length()) {
                val sec = sections.optJSONObject(i) ?: continue
                if (sec.optString("type") == "SONG") {
                    val meta = sec.optJSONArray("metadata") ?: continue
                    for (j in 0 until meta.length()) {
                        val m = meta.optJSONObject(j) ?: continue
                        when (m.optString("title").lowercase()) {
                            "album" -> album = m.optString("text")
                            "released" -> releaseDate = m.optString("text")
                        }
                    }
                }
            }
        }

        var previewUrl = ""
        val actions = trackObj.optJSONObject("hub")?.optJSONArray("actions")
        if (actions != null) {
            for (i in 0 until actions.length()) {
                val a = actions.optJSONObject(i) ?: continue
                if (a.optString("type") == "uri" && a.optString("uri").endsWith(".m4a")) {
                    previewUrl = a.optString("uri")
                    break
                }
            }
        }

        val track = TrackItem(
            id = "shazam_${trackObj.optString("key").ifBlank { "${title}_$artist".hashCode() }}",
            title = title,
            artist = artist,
            album = album,
            artworkUrl = artwork,
            previewUrl = previewUrl,
            genre = genre,
            releaseDate = releaseDate,
            isrc = isrc,
            shazamUrl = shareHref,
            recognizedAtMs = System.currentTimeMillis(),
            recognizedOffsetSec = offset,
            recognizedAnchorElapsedMs = windowStartElapsedMs,
        )
        return RecognitionOutcome.Matched(CatalogRepository.enrichTrack(track))
    }

    private suspend fun recognizeWithAudD(
        pcmBytes: ByteArray,
        sampleRate: Int,
        apiToken: String,
    ): RecognitionOutcome {
        val token = apiToken.trim()
        if (token.isBlank()) {
            return RecognitionOutcome.Error(
                "Add your AudD API token in Settings or switch back to Shazam Fingerprint (Free)."
            )
        }
        val wavBytes = wrapPcmAsWav(pcmBytes, sampleRate, channels = 1, bitsPerSample = 16)
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("api_token", token)
            .addFormDataPart("return", "apple_music,spotify")
            .addFormDataPart(
                "file",
                "sample.wav",
                wavBytes.toRequestBody("audio/wav".toMediaType()),
            )
            .build()

        val resp = NetworkClient.postBody("https://api.audd.io/", body, client = NetworkClient.recognitionHttp)
        if (!resp.success) {
            return RecognitionOutcome.Error(resp.error ?: "AudD HTTP ${resp.code}")
        }
        return try {
            val root = JSONObject(resp.body)
            if (root.optString("status") != "success") {
                val errMsg = root.optJSONObject("error")?.optString("error_message").orEmpty()
                return RecognitionOutcome.Error(errMsg.ifBlank { "AudD recognition error." })
            }
            val result = root.optJSONObject("result") ?: return RecognitionOutcome.NoMatch
            val title = result.optString("title")
            val artist = result.optString("artist")
            if (title.isBlank()) return RecognitionOutcome.NoMatch
            val apple = result.optJSONObject("apple_music")
            val artTemplate = apple?.optJSONObject("artwork")?.optString("url").orEmpty()
            val art = artTemplate.replace("{w}", "800").replace("{h}", "800")
            val preview = apple?.optJSONArray("previews")?.optJSONObject(0)?.optString("url").orEmpty()
            val track = TrackItem(
                id = "audd_${result.optString("song_link").hashCode()}",
                title = title,
                artist = artist,
                album = result.optString("album"),
                artworkUrl = art,
                previewUrl = preview,
                releaseDate = result.optString("release_date"),
                appleMusicUrl = apple?.optString("url").orEmpty(),
                shazamUrl = result.optString("song_link"),
                recognizedAtMs = System.currentTimeMillis(),
            )
            RecognitionOutcome.Matched(CatalogRepository.enrichTrack(track))
        } catch (e: Exception) {
            RecognitionOutcome.Error(e.message ?: "Failed to parse AudD response.")
        }
    }

    private fun computeNormalizedRms(bytes: ByteArray, length: Int): Float {
        var sum = 0.0
        val count = length / 2
        if (count == 0) return 0f
        var i = 0
        while (i + 1 < length) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val norm = sample / 32768.0
            sum += norm * norm
            i += 2
        }
        val rms = sqrt(sum / count).toFloat()
        return (rms * 5.2f).coerceIn(0f, 1f)
    }

    private fun wrapPcmAsWav(pcm: ByteArray, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val totalDataLen = pcm.size + 36
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(totalDataLen)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(1.toShort()) // PCM
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort((channels * bitsPerSample / 8).toShort())
        header.putShort(bitsPerSample.toShort())
        header.put("data".toByteArray())
        header.putInt(pcm.size)
        return header.array() + pcm
    }
}
