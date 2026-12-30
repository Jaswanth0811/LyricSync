package com.shazam.clone

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.shazam.clone.service.PopupOverlayService

/**
 * Translucent zero-flash trampoline launched from the Android Quick Settings Tile.
 *
 * Android 14/15/16 (and OEM skins like Vivo Funtouch/OriginOS) block starting a
 * `foregroundServiceType="microphone"` service directly from a TileService.
 * Launching this brief translucent Activity via `startActivityAndCollapse(PendingIntent)`
 * puts LyricSync in a legitimate while-in-use state so PopupOverlayService can start
 * cleanly over whatever app the user is currently viewing without crashing.
 */
class PopupLaunchActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var launched = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onResume() {
        super.onResume()
        if (launched) return
        launched = true

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        val hasOverlay = Settings.canDrawOverlays(this)

        if (!hasMic || !hasOverlay) {
            val setupIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(ShazamTileService.EXTRA_REQUEST_OVERLAY_AND_POPUP, true)
            }
            runCatching { startActivity(setupIntent) }
            finishSilently()
            return
        }

        // Wait one frame while the activity is genuinely in foreground, then start the FGS
        handler.post {
            val started = PopupOverlayService.start(this)
            if (!started) {
                Toast.makeText(
                    this,
                    "Please open LyricSync once to enable Quick Tile overlay.",
                    Toast.LENGTH_SHORT,
                ).show()
                finishSilently()
                return@post
            }

            // Keep this translucent activity alive briefly until PopupOverlayService completes startForeground
            var waitedMs = 0L
            val checker = object : Runnable {
                override fun run() {
                    if (isFinishing || isDestroyed) return
                    if (PopupOverlayService.isActive || waitedMs >= 900L) {
                        finishSilently()
                    } else {
                        waitedMs += 60L
                        handler.postDelayed(this, 60L)
                    }
                }
            }
            handler.postDelayed(checker, 80L)
        }
    }

    private fun finishSilently() {
        if (!isFinishing) {
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
