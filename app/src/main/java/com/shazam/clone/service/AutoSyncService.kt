package com.shazam.clone.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.shazam.clone.MainActivity
import com.shazam.clone.R
import com.shazam.clone.data.Storage
import com.shazam.clone.model.TrackItem
import com.shazam.clone.recognition.AudioRecognitionEngine
import com.shazam.clone.recognition.RecognitionOutcome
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
import kotlinx.coroutines.withContext
import java.net.URL

/**
 * Continuous background Auto Sync service.
 * Keeps the microphone listening continuously and posts a rich notification
 * whenever a song is recognized, with a direct tap action to open live synced lyrics.
 */
class AutoSyncService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val engine = AudioRecognitionEngine()
    private lateinit var storage: Storage
    private lateinit var nm: NotificationManager
    private var loopJob: Job? = null
    private var lastSongKey: String = ""
    private var lastMatchTimeMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        storage = Storage(this)
        nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            Toast.makeText(this, "Grant Microphone permission to use Auto Sync.", Toast.LENGTH_SHORT).show()
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        val ongoing = buildStatusNotification("Listening continuously for songs...")
        val fgOk = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIF_ID_STATUS,
                    ongoing,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    } else 0,
                )
            } else {
                startForeground(NOTIF_ID_STATUS, ongoing)
            }
            true
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Couldn't start Auto Sync (${e.javaClass.simpleName}).",
                Toast.LENGTH_SHORT,
            ).show()
            false
        }
        if (!fgOk) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        _isRunning.value = true
        val settings = storage.loadSettings()
        if (!settings.autoSyncEnabled) {
            storage.saveSettings(settings.copy(autoSyncEnabled = true))
        }
        startContinuousLoop()
        return START_STICKY
    }

    private fun startContinuousLoop() {
        if (loopJob?.isActive == true) return
        loopJob = scope.launch {
            while (isActive) {
                val settings = storage.loadSettings()
                val outcome = engine.listenAndRecognize(
                    engine = settings.recognitionEngine,
                    auddApiToken = settings.auddApiToken,
                    onAmplitude = {},
                    onPhase = {},
                    maxSeconds = 9,
                    isResync = false,
                )

                if (outcome is RecognitionOutcome.Matched) {
                    val track = outcome.track
                    val key = track.cacheKey
                    val now = System.currentTimeMillis()
                    if (key != lastSongKey || now - lastMatchTimeMs > 90_000L) {
                        lastSongKey = key
                        lastMatchTimeMs = now
                        storage.prependHistoryTrack(track)
                        val art = downloadThumbnail(track.artworkUrl)
                        postSongNotification(track, art)
                        nm.notify(
                            NOTIF_ID_STATUS,
                            buildStatusNotification("Last matched: ${track.title} · Listening..."),
                        )
                    }
                    delay(4_000L)
                } else if (outcome is RecognitionOutcome.Error) {
                    nm.notify(
                        NOTIF_ID_STATUS,
                        buildStatusNotification("Paused: ${outcome.message}"),
                    )
                    delay(6_000L)
                } else {
                    delay(1_800L)
                }
            }
        }
    }

    private fun postSongNotification(track: TrackItem, art: Bitmap?) {
        val openIntent = buildOpenTrackIntent(this, track)
        val pi = PendingIntent.getActivity(
            this,
            track.id.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notif = NotificationCompat.Builder(this, CHANNEL_MATCHES)
            .setSmallIcon(R.drawable.ic_shazam_tile)
            .setContentTitle(track.title)
            .setContentText(track.artist)
            .setSubText("LyricSync Auto Sync")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("${track.artist}${if (track.album.isNotBlank()) " · ${track.album}" else ""}\nTap to open live synced lyrics")
            )
            .setLargeIcon(art)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        nm.notify(NOTIF_ID_LAST_MATCH, notif)
    }

    private fun buildStatusNotification(statusText: String): Notification {
        val openAppPi = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPi = PendingIntent.getService(
            this,
            101,
            Intent(this, AutoSyncService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_shazam_tile)
            .setContentTitle("Auto Sync is on")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPi)
            .addAction(0, "Stop", stopPi)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_STATUS,
                    "Auto Sync Listening",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Ongoing status while Auto Sync listens in the background"
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_MATCHES,
                    "Auto Sync Song Matches",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "Notifications showing songs identified by Auto Sync"
                }
            )
        }
    }

    private suspend fun downloadThumbnail(url: String): Bitmap? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        runCatching {
            URL(url).openStream().use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }

    private fun stopSelfCleanly() {
        loopJob?.cancel()
        _isRunning.value = false
        val settings = storage.loadSettings()
        if (settings.autoSyncEnabled) {
            storage.saveSettings(settings.copy(autoSyncEnabled = false))
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        loopJob?.cancel()
        _isRunning.value = false
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.shazam.clone.action.START_AUTO_SYNC"
        const val ACTION_STOP = "com.shazam.clone.action.STOP_AUTO_SYNC"
        private const val CHANNEL_STATUS = "lyricsync_auto_sync"
        private const val CHANNEL_MATCHES = "lyricsync_matches"
        private const val NOTIF_ID_STATUS = 4101
        private const val NOTIF_ID_LAST_MATCH = 4102

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context): Boolean {
            return try {
                val intent = Intent(context, AutoSyncService::class.java).apply { action = ACTION_START }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (_: Exception) {
                false
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context, AutoSyncService::class.java).apply { action = ACTION_STOP }
                context.startService(intent)
            }
        }

        fun buildOpenTrackIntent(context: Context, track: TrackItem): Intent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_TRACK_TITLE, track.title)
                putExtra(MainActivity.EXTRA_OPEN_TRACK_ARTIST, track.artist)
                putExtra(MainActivity.EXTRA_OPEN_TRACK_ALBUM, track.album)
                putExtra(MainActivity.EXTRA_OPEN_TRACK_ARTWORK, track.artworkUrl)
                putExtra(MainActivity.EXTRA_OPEN_TRACK_PREVIEW, track.previewUrl)
                putExtra(MainActivity.EXTRA_OPEN_TRACK_DURATION, track.durationMs)
                putExtra(MainActivity.EXTRA_OPEN_TRACK_GENRE, track.genre)
                putExtra(MainActivity.EXTRA_OPEN_TRACK_RELEASE, track.releaseDate)
                putExtra(MainActivity.EXTRA_OPEN_TRACK_ISRC, track.isrc)
                putExtra(MainActivity.EXTRA_OPEN_TRACK_SHAZAM_URL, track.shazamUrl)
                putExtra(MainActivity.EXTRA_OPEN_TRACK_APPLE_URL, track.appleMusicUrl)
                putExtra(MainActivity.EXTRA_OPEN_TRACK_OFFSET_SEC, track.recognizedOffsetSec)
                putExtra(MainActivity.EXTRA_OPEN_TRACK_ANCHOR_ELAPSED, track.recognizedAnchorElapsedMs)
                putExtra(MainActivity.EXTRA_OPEN_TRACK_ID, track.id)
            }
    }
}
