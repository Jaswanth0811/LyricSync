package com.shazam.clone.service

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.shazam.clone.MainActivity
import com.shazam.clone.R
import com.shazam.clone.data.Storage
import com.shazam.clone.lyrics.LyricsRepository
import com.shazam.clone.lyrics.LyricsTransformService
import com.shazam.clone.model.AppSettings
import com.shazam.clone.model.LyricsResult
import com.shazam.clone.model.PopupGlassTheme
import com.shazam.clone.model.TrackItem
import com.shazam.clone.recognition.AudioRecognitionEngine
import com.shazam.clone.recognition.RecognitionOutcome
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Crash-proof floating Liquid Glass overlay matching `Shazam_Liquid_Glass_Overlay-hoeg2a.html`:
 *
 * - ZERO `removeAllViews()` re-parenting: uses a stable `FrameLayout` with permanent sibling Views
 *   and updates only visibility + LayoutParams via guarded `wm.updateViewLayout()`.
 * - Translucent greyish Smoky Glass default (plus Slate Mist / Soft Pearl) so letters remain crisp
 *   and legible over any wallpaper or app.
 * - 6 Exact States:
 *   1. IDLE    — Frosted 54dp circular bubble (NO idle pulse ring!)
 *   2. LISTEN  — 3 concentric blue Shazam ripples + 128×40dp "Listening…" pill beside bubble
 *   3. MATCH   — 136×42dp "Identifying…" pill with diagonal shimmer + rotating arc spinner
 *   4. FOUND   — 218×54dp pill with 34dp album tile, title, uppercase artist & 3-bar mini EQ
 *   5. LYRICS  — 236×50dp horizontal single-line syllable sweep pill with 22dp × button &
 *                2dp hairline progress bar. Instrumental 3 dots (`•••`) appear ONLY during active
 *                >= 4s music breaks and disappear immediately once vocals resume.
 *   6. CARD    — 264×152dp drop-below mini-player with Lyrics chip, scrubber, Open App & Close.
 */
class PopupOverlayService : Service() {

    private enum class OverlayState { IDLE, LISTEN, MATCH, FOUND, LYRICS, CARD }

    private lateinit var wm: WindowManager
    private lateinit var storage: Storage
    private lateinit var lyricsRepo: LyricsRepository
    private lateinit var transformService: LyricsTransformService
    private val engine = AudioRecognitionEngine()

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        if (!isDestroyed) {
            runCatching {
                Toast.makeText(
                    this@PopupOverlayService,
                    "LyricSync Pop-Up recovered (${throwable.javaClass.simpleName})",
                    Toast.LENGTH_SHORT,
                ).show()
            }
            setOverlayState(OverlayState.IDLE)
        }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + exceptionHandler)

    @Volatile
    private var isDestroyed = false

    private var rootFrame: FrameLayout? = null
    private var wmParams: WindowManager.LayoutParams? = null
    private var bubbleCluster: FrameLayout? = null
    private var rippleView: ShazamRippleView? = null
    private var bubbleGlass: FrameLayout? = null
    private var bubbleArtView: ImageView? = null
    private var popupSurface: FrameLayout? = null

    // State panes
    private var paneListen: LinearLayout? = null
    private var listenDotView: ListeningDotView? = null
    private var paneMatch: FrameLayout? = null
    private var matchShimmer: ShimmerSweepView? = null
    private var matchSpinner: SpinArcView? = null
    private var paneFound: LinearLayout? = null
    private var foundArtView: ImageView? = null
    private var foundTitleTv: TextView? = null
    private var foundArtistTv: TextView? = null
    private var foundEqView: MiniEqView? = null

    private var paneLyrics: FrameLayout? = null
    private var lyricSweepView: SyllableSweepTextView? = null
    private var lyricHairline: HairlineProgressView? = null
    private var lyricCloseDot: TextView? = null

    private var paneCard: LinearLayout? = null
    private var cardArtView: ImageView? = null
    private var cardTitleTv: TextView? = null
    private var cardArtistTv: TextView? = null
    private var cardLyricsBtn: TextView? = null
    private var cardOpenBtn: TextView? = null
    private var cardCloseBtn: TextView? = null
    private var cardScrubber: SeekBar? = null
    private var cardTimeCurTv: TextView? = null
    private var cardTimeTotTv: TextView? = null
    private var cardPrevBtn: TextView? = null
    private var cardPlayBtn: TextView? = null
    private var cardNextBtn: TextView? = null

    private var closeTargetRoot: FrameLayout? = null
    private var closeTargetPill: LinearLayout? = null
    private var closeTargetVisible: Boolean = false
    private var isOverCloseTarget: Boolean = false
    private var lyricLineCount: Int = 1

    private var artSpinAnimator: ObjectAnimator? = null
    private var snapAnimator: ValueAnimator? = null

    private var listenJob: Job? = null
    private var lyricsLoopJob: Job? = null
    private var currentState: OverlayState = OverlayState.IDLE
    private var settings: AppSettings = AppSettings()
    private var currentTrack: TrackItem? = null
    private var currentLyrics: LyricsResult? = null
    private var isClockPlaying: Boolean = true
    private var dockedRight: Boolean = true
    private var clockBaseMs: Long = 0L
    private var clockAnchorElapsedMs: Long = 0L
    private var isScrubbing: Boolean = false
    private var lastLineIdx: Int = -1
    private var anchorY: Int = 0
    private var density: Float = 1f
    private var screenW: Int = 1080
    private var screenH: Int = 2400

    private val clusterOuterDp = 96
    private val bubbleDp = 54
    private val bubbleEdgeInsetDp = (clusterOuterDp - bubbleDp) / 2 // 21dp ripple halo margin

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        storage = Storage(this)
        lyricsRepo = LyricsRepository(storage)
        transformService = LyricsTransformService(storage)
        density = resources.displayMetrics.density
        screenW = resources.displayMetrics.widthPixels
        screenH = resources.displayMetrics.heightPixels
        ensureChannel()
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
            showToastSafe("Grant Microphone permission to use LyricSync Pop-Up.")
            stopSelfCleanly()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            showToastSafe("Allow 'Display over other apps' in Settings.")
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        settings = storage.loadSettings()

        val fgOk = try {
            val notif = buildForegroundNotif()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIF_ID,
                    notif,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    } else 0,
                )
            } else {
                startForeground(NOTIF_ID, notif)
            }
            true
        } catch (e: Exception) {
            showToastSafe("Couldn't start LyricSync Pop-Up (${e.javaClass.simpleName}). Open the app once and try again.")
            false
        }

        if (!fgOk) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        isActive = true

        if (rootFrame == null) {
            anchorY = dp(if (settings.popupSafeZone) 140 else 48)
            buildOverlayViews()
        } else {
            applyThemeToViews()
        }

        startListeningFlow()
        return START_NOT_STICKY
    }

    private fun dp(v: Int): Int = (v * density).toInt()
    private fun dpf(v: Float): Float = v * density

    @SuppressLint("ClickableViewAccessibility")
    private fun buildOverlayViews() {
        val root = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }

        val outerPx = dp(clusterOuterDp)
        val bubblePx = dp(bubbleDp)

        // Permanent bubble cluster (NEVER removed/re-added!)
        val cluster = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }

        val ripples = ShazamRippleView(this)
        cluster.addView(ripples, FrameLayout.LayoutParams(outerPx, outerPx, Gravity.CENTER))

        val bGlass = FrameLayout(this).apply {
            elevation = dpf(10f)
            clipChildren = true
            clipToPadding = true
        }
        val bArt = ImageView(this).apply {
            setImageResource(R.drawable.lyricsync_logo_white)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = dp(12)
            setPadding(pad, pad, pad, pad)
        }
        bGlass.addView(bArt, FrameLayout.LayoutParams(bubblePx, bubblePx, Gravity.CENTER))
        cluster.addView(bGlass, FrameLayout.LayoutParams(bubblePx, bubblePx, Gravity.CENTER))

        // Permanent morphing glass surface (sibling to cluster — NEVER re-parented!)
        val surface = FrameLayout(this).apply {
            visibility = View.GONE
            elevation = dpf(12f)
            clipChildren = true
            clipToPadding = true
        }

        // ── State 2: LISTEN (128×40dp horizontal capsule) ──
        val pListen = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(14), 0)
            visibility = View.GONE
            setOnClickListener {
                listenJob?.cancel()
                setOverlayState(OverlayState.IDLE)
            }
        }
        val lDot = ListeningDotView(this)
        pListen.addView(lDot, LinearLayout.LayoutParams(dp(16), dp(16)).apply { rightMargin = dp(8) })
        val lTv = TextView(this).apply {
            text = "Listening…"
            tag = "primary"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
        }
        pListen.addView(lTv)
        surface.addView(pListen, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // ── State 3: MATCH (136×42dp horizontal capsule with shimmer & spin arc) ──
        val pMatch = FrameLayout(this).apply {
            visibility = View.GONE
        }
        val mShimmer = ShimmerSweepView(this)
        pMatch.addView(mShimmer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val mRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.CENTER_HORIZONTAL
            setPadding(dp(12), 0, dp(12), 0)
        }
        val mSpin = SpinArcView(this)
        mRow.addView(mSpin, LinearLayout.LayoutParams(dp(16), dp(16)).apply { rightMargin = dp(8) })
        val mTv = TextView(this).apply {
            text = "Identifying…"
            tag = "primary"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
        }
        mRow.addView(mTv)
        pMatch.addView(mRow, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        surface.addView(pMatch, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // ── State 4: FOUND (218×54dp horizontal capsule with album tile & mini EQ) ──
        val pFound = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(13), 0)
            visibility = View.GONE
            setOnClickListener {
                if (currentLyrics != null) setOverlayState(OverlayState.LYRICS)
                else openFullTrackAndClose()
            }
        }
        val fArt = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                cornerRadius = dpf(10f)
                setColor(Color.parseColor("#33FFFFFF"))
            }
            clipToOutline = true
        }
        pFound.addView(fArt, LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(10) })
        val fCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val fTitle = TextView(this).apply {
            tag = "primary"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val fArtist = TextView(this).apply {
            tag = "muted"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setTypeface(null, Typeface.BOLD)
            isAllCaps = true
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        fCol.addView(fTitle)
        fCol.addView(fArtist)
        pFound.addView(fCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        val fEq = MiniEqView(this)
        pFound.addView(fEq, LinearLayout.LayoutParams(dp(14), dp(14)))
        surface.addView(pFound, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // ── State 5: LYRICS (248×50dp for 1 line, 64dp for 2 lines + 22dp × close dot + 2dp hairline) ──
        val pLyrics = FrameLayout(this).apply {
            visibility = View.GONE
            setOnClickListener { setOverlayState(OverlayState.CARD) }
        }
        val lRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(15), dp(5), dp(10), dp(7))
        }
        val lSweep = SyllableSweepTextView(this).apply {
            onLineCountChanged = { count ->
                val clamped = count.coerceIn(1, 2)
                if (!isDestroyed && clamped != lyricLineCount) {
                    lyricLineCount = clamped
                    if (currentState == OverlayState.LYRICS) {
                        layoutForCurrentState()
                    }
                }
            }
        }
        lRow.addView(lSweep, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { rightMargin = dp(8) })
        val lClose = TextView(this).apply {
            text = "✕"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setOnClickListener {
                lyricsLoopJob?.cancel()
                setOverlayState(OverlayState.IDLE)
            }
        }
        lRow.addView(lClose, LinearLayout.LayoutParams(dp(22), dp(22)))
        pLyrics.addView(lRow, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val lHair = HairlineProgressView(this)
        pLyrics.addView(
            lHair,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(2), Gravity.BOTTOM).apply {
                leftMargin = dp(16)
                rightMargin = dp(16)
                bottomMargin = dp(5)
            },
        )
        surface.addView(pLyrics, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // ── State 6: CARD (264×152dp drop-below mini-player matching HTML) ──
        val pCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(11))
            visibility = View.GONE
        }
        val cHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cArt = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                cornerRadius = dpf(13f)
                setColor(Color.parseColor("#33FFFFFF"))
            }
            clipToOutline = true
        }
        cHeader.addView(cArt, LinearLayout.LayoutParams(dp(44), dp(44)).apply { rightMargin = dp(10) })
        val cMeta = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cTitle = TextView(this).apply {
            tag = "primary"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val cArtist = TextView(this).apply {
            tag = "muted"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setTypeface(null, Typeface.BOLD)
            isAllCaps = true
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        cMeta.addView(cTitle)
        cMeta.addView(cArtist)
        cHeader.addView(cMeta, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })

        val cLyricsBtn = TextView(this).apply {
            text = "Lyrics"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { setOverlayState(OverlayState.LYRICS) }
        }
        cHeader.addView(cLyricsBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(4) })

        val cOpenBtn = makeChipCircleBtn("↗") { openFullTrackAndClose() }
        cHeader.addView(cOpenBtn, LinearLayout.LayoutParams(dp(24), dp(24)).apply { rightMargin = dp(4) })

        val cCloseBtn = makeChipCircleBtn("✕") { stopSelfCleanly() }
        cHeader.addView(cCloseBtn, LinearLayout.LayoutParams(dp(24), dp(24)))
        pCard.addView(cHeader)

        val cScrubber = SeekBar(this).apply {
            max = 180_000
            setPadding(dp(2), 0, dp(2), 0)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        clockBaseMs = progress.toLong()
                        clockAnchorElapsedMs = SystemClock.elapsedRealtime()
                        syncLyricsUI(progress.toLong())
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) { isScrubbing = true }
                override fun onStopTrackingTouch(sb: SeekBar?) { isScrubbing = false }
            })
        }
        pCard.addView(cScrubber, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(24)).apply { topMargin = dp(8) })

        val cTimes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(2), 0, dp(2), 0)
        }
        val tCur = TextView(this).apply {
            text = "0:00"
            tag = "muted"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
        }
        val tTot = TextView(this).apply {
            text = "0:00"
            tag = "muted"
            gravity = Gravity.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
        }
        cTimes.addView(tCur, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        cTimes.addView(tTot, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        pCard.addView(cTimes)

        val cCtrls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        }
        val cPrev = makeChipCircleBtn("⏮") { jumpLine(-1) }
        val cPlay = TextView(this).apply {
            text = "⏸"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setOnClickListener { toggleOverlayClock() }
        }
        val cNext = makeChipCircleBtn("⏭") { jumpLine(+1) }
        cCtrls.addView(cPrev, LinearLayout.LayoutParams(dp(28), dp(28)).apply { rightMargin = dp(18) })
        cCtrls.addView(cPlay, LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(18) })
        cCtrls.addView(cNext, LinearLayout.LayoutParams(dp(28), dp(28)))
        pCard.addView(cCtrls)
        surface.addView(pCard, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // Add surface & cluster ONCE — never remove or re-parent them!
        root.addView(surface, FrameLayout.LayoutParams(dp(236), dp(50)))
        root.addView(cluster, FrameLayout.LayoutParams(outerPx, outerPx))

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 0
            y = anchorY
        }

        // Touch handling strictly on the 54dp bubble center area:
        // - Tap Disk in FOUND/LYRICS/CARD -> open the app directly to the live song!
        // - Hold & drag -> shows bottom Liquid Glass Close box; drop inside to close popup.
        // - Release elsewhere -> springs cleanly back to the left/right edge.
        var downRawX = 0f
        var downRawY = 0f
        var startWmX = 0
        var startWmY = 0
        var moved = false

        bGlass.setOnTouchListener { v, ev ->
            if (isDestroyed) return@setOnTouchListener false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    startWmX = lp.x
                    startWmY = lp.y
                    moved = false
                    v.animate().scaleX(0.93f).scaleY(0.93f).setDuration(120L).start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downRawX
                    val dy = ev.rawY - downRawY
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) {
                        if (!moved) {
                            moved = true
                            showCloseTarget()
                        }
                    }
                    val minTop = dp(if (settings.popupSafeZone) 108 else 32)
                    // Allow dragging all the way down into the bottom Close box!
                    val maxTop = (screenH - dp(56)).coerceAtLeast(minTop)
                    lp.x = (startWmX + (if (dockedRight) -dx else dx)).toInt()
                    lp.y = (startWmY + dy).toInt().coerceIn(minTop, maxTop)
                    anchorY = lp.y
                    safeUpdateViewLayout(root, lp)
                    if (moved) {
                        setCloseTargetHovered(isPointInCloseTarget(ev.rawX, ev.rawY))
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(180L).start()
                    val shouldClose = moved && isOverCloseTarget && ev.actionMasked == MotionEvent.ACTION_UP
                    hideCloseTarget()
                    if (shouldClose) {
                        vibrateTick(35L)
                        stopSelfCleanly()
                        return@setOnTouchListener true
                    }
                    if (!moved && ev.actionMasked == MotionEvent.ACTION_UP) {
                        when (currentState) {
                            OverlayState.IDLE -> startListeningFlow()
                            OverlayState.LISTEN -> {
                                listenJob?.cancel()
                                setOverlayState(OverlayState.IDLE)
                            }
                            OverlayState.MATCH -> {}
                            OverlayState.FOUND, OverlayState.LYRICS, OverlayState.CARD -> openFullTrackAndClose()
                        }
                    } else if (moved) {
                        // Clamp bubble vertically back into a comfortable zone when not closing
                        val minTop = dp(if (settings.popupSafeZone) 108 else 32)
                        val safeMaxTop = (screenH - dp(if (currentState == OverlayState.CARD) 240 else 140)).coerceAtLeast(minTop)
                        if (lp.y > safeMaxTop) {
                            lp.y = safeMaxTop
                            anchorY = safeMaxTop
                        }
                        dockedRight = ev.rawX >= screenW / 2f
                        layoutForCurrentState()
                        val targetX = dockedEdgeOffsetX()
                        val fromX = lp.x
                        snapAnimator = ValueAnimator.ofInt(fromX, targetX).apply {
                            duration = 360L
                            interpolator = OvershootInterpolator(0.9f)
                            addUpdateListener {
                                if (!isDestroyed && rootFrame != null) {
                                    lp.x = (it.animatedValue as? Int) ?: targetX
                                    safeUpdateViewLayout(root, lp)
                                }
                            }
                            start()
                        }
                    }
                    true
                }
                else -> false
            }
        }

        // Build non-touchable bottom drag-to-close Liquid Glass box
        val closeRoot = FrameLayout(this).apply {
            visibility = View.GONE
            alpha = 0f
            clipChildren = false
            clipToPadding = false
        }
        val closePill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            elevation = dpf(14f)
            setPadding(dp(22), dp(12), dp(22), dp(12))
            translationY = dpf(24f)
            background = GradientDrawable().apply {
                cornerRadius = dpf(999f)
                setColor(Color.parseColor("#CC262932"))
                setStroke(dp(1), Color.parseColor("#66FFFFFF"))
            }
        }
        val closeIcon = TextView(this).apply {
            text = "✕"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, dp(8), 0)
        }
        val closeLabel = TextView(this).apply {
            text = "Close"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(null, Typeface.BOLD)
        }
        closePill.addView(closeIcon)
        closePill.addView(closeLabel)
        closeRoot.addView(
            closePill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        val closeLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(48)
        }

        // Bind refs
        rootFrame = root
        wmParams = lp
        bubbleCluster = cluster
        rippleView = ripples
        bubbleGlass = bGlass
        bubbleArtView = bArt
        popupSurface = surface

        paneListen = pListen
        listenDotView = lDot
        paneMatch = pMatch
        matchShimmer = mShimmer
        matchSpinner = mSpin
        paneFound = pFound
        foundArtView = fArt
        foundTitleTv = fTitle
        foundArtistTv = fArtist
        foundEqView = fEq

        paneLyrics = pLyrics
        lyricSweepView = lSweep
        lyricHairline = lHair
        lyricCloseDot = lClose

        paneCard = pCard
        cardArtView = cArt
        cardTitleTv = cTitle
        cardArtistTv = cArtist
        cardLyricsBtn = cLyricsBtn
        cardOpenBtn = cOpenBtn
        cardCloseBtn = cCloseBtn
        cardScrubber = cScrubber
        cardTimeCurTv = tCur
        cardTimeTotTv = tTot
        cardPrevBtn = cPrev
        cardPlayBtn = cPlay
        cardNextBtn = cNext

        closeTargetRoot = closeRoot
        closeTargetPill = closePill

        applyThemeToViews()
        layoutForCurrentState()

        try {
            wm.addView(root, lp)
            runCatching { wm.addView(closeRoot, closeLp) }
        } catch (e: Exception) {
            showToastSafe("Overlay error: ${e.javaClass.simpleName}")
            stopSelfCleanly()
        }
    }

    private fun isPointInCloseTarget(rawX: Float, rawY: Float): Boolean {
        val cx = screenW / 2f
        val cy = screenH - dpf(74f)
        val dist = hypot((rawX - cx).toDouble(), (rawY - cy).toDouble())
        return dist <= dpf(82f) || (abs(rawX - cx) <= dpf(96f) && rawY >= screenH - dpf(132f))
    }

    private fun showCloseTarget() {
        val root = closeTargetRoot ?: return
        val pill = closeTargetPill ?: return
        if (closeTargetVisible || isDestroyed) return
        closeTargetVisible = true
        isOverCloseTarget = false
        pill.background = GradientDrawable().apply {
            cornerRadius = dpf(999f)
            setColor(Color.parseColor("#CC262932"))
            setStroke(dp(1), Color.parseColor("#66FFFFFF"))
        }
        pill.scaleX = 1f
        pill.scaleY = 1f
        root.visibility = View.VISIBLE
        root.animate().cancel()
        pill.animate().cancel()
        root.animate().alpha(1f).setDuration(170L).start()
        pill.animate().translationY(0f).setDuration(220L).setInterpolator(OvershootInterpolator(0.8f)).start()
    }

    private fun setCloseTargetHovered(hovered: Boolean) {
        if (hovered == isOverCloseTarget) return
        isOverCloseTarget = hovered
        val pill = closeTargetPill ?: return
        if (hovered) vibrateTick(22L)
        pill.background = GradientDrawable().apply {
            cornerRadius = dpf(999f)
            if (hovered) {
                setColor(Color.parseColor("#E6EF4444"))
                setStroke(dp(1.5f.toInt().coerceAtLeast(1)), Color.parseColor("#CCFFFFFF"))
            } else {
                setColor(Color.parseColor("#CC262932"))
                setStroke(dp(1), Color.parseColor("#66FFFFFF"))
            }
        }
        val targetScale = if (hovered) 1.14f else 1f
        pill.animate().scaleX(targetScale).scaleY(targetScale).setDuration(140L).start()
    }

    private fun hideCloseTarget() {
        val root = closeTargetRoot ?: return
        val pill = closeTargetPill ?: return
        closeTargetVisible = false
        isOverCloseTarget = false
        root.animate().cancel()
        pill.animate().cancel()
        pill.animate().translationY(dpf(24f)).scaleX(1f).scaleY(1f).setDuration(150L).start()
        root.animate().alpha(0f).setDuration(150L).withEndAction {
            if (!closeTargetVisible) root.visibility = View.GONE
        }.start()
    }

    private fun vibrateTick(ms: Long) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(ms)
            }
        }
    }

    private fun dockedEdgeOffsetX(): Int = 0

    private fun makeChipCircleBtn(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setOnClickListener { onClick() }
        }

    private data class GlassPaletteColors(
        val bgTop: Int,
        val bgBottom: Int,
        val border: Int,
        val textPrimary: Int,
        val textMuted: Int,
        val chipBg: Int,
        val chipBorder: Int,
        val lyricActive: Int,
        val hairlineTrack: Int,
        val isLight: Boolean,
    )

    private fun paletteFor(theme: PopupGlassTheme): GlassPaletteColors = when (theme) {
        // Slightly greyish smoky glass so white letters stay crisp over ANY app/wallpaper
        PopupGlassTheme.SMOKY -> GlassPaletteColors(
            bgTop = Color.parseColor("#B83A3E48"),
            bgBottom = Color.parseColor("#CC262932"),
            border = Color.parseColor("#47FFFFFF"),
            textPrimary = Color.WHITE,
            textMuted = Color.parseColor("#C7EBEEF4"),
            chipBg = Color.parseColor("#2BFFFFFF"),
            chipBorder = Color.parseColor("#3DFFFFFF"),
            lyricActive = Color.WHITE,
            hairlineTrack = Color.parseColor("#38FFFFFF"),
            isLight = false,
        )
        PopupGlassTheme.SLATE -> GlassPaletteColors(
            bgTop = Color.parseColor("#CF2A2F3B"),
            bgBottom = Color.parseColor("#E01B1E28"),
            border = Color.parseColor("#33FFFFFF"),
            textPrimary = Color.parseColor("#F8FAFC"),
            textMuted = Color.parseColor("#B8D6DEEC"),
            chipBg = Color.parseColor("#24FFFFFF"),
            chipBorder = Color.parseColor("#30FFFFFF"),
            lyricActive = Color.parseColor("#E0F2FE"),
            hairlineTrack = Color.parseColor("#33FFFFFF"),
            isLight = false,
        )
        PopupGlassTheme.PEARL -> GlassPaletteColors(
            bgTop = Color.parseColor("#E6FFFFFF"),
            bgBottom = Color.parseColor("#D9F0EEEC"),
            border = Color.parseColor("#F2FFFFFF"),
            textPrimary = Color.parseColor("#1C1917"),
            textMuted = Color.parseColor("#A31C1917"),
            chipBg = Color.parseColor("#171C1917"),
            chipBorder = Color.parseColor("#241C1917"),
            lyricActive = Color.parseColor("#1D4ED8"),
            hairlineTrack = Color.parseColor("#281C1917"),
            isLight = true,
        )
    }

    private fun makeGlassDrawable(p: GlassPaletteColors, radiusPx: Float, listeningGlow: Boolean = false): LayerDrawable {
        val base = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(p.bgTop, p.bgBottom),
        ).apply {
            cornerRadius = radiusPx
            setStroke(
                dp(1),
                if (listeningGlow) Color.parseColor("#9993C5FD") else p.border,
            )
        }
        val specular = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor(if (p.isLight) "#55FFFFFF" else "#2BFFFFFF"), Color.TRANSPARENT),
        ).apply {
            cornerRadius = radiusPx
        }
        return LayerDrawable(arrayOf(base, specular))
    }

    private fun applyThemeToViews() {
        val theme = settings.popupGlassTheme
        val p = paletteFor(theme)

        fun tintRecursive(v: View) {
            if (v is TextView) {
                when (v.tag) {
                    "primary" -> v.setTextColor(p.textPrimary)
                    "muted" -> v.setTextColor(p.textMuted)
                }
            } else if (v is LinearLayout) {
                for (i in 0 until v.childCount) tintRecursive(v.getChildAt(i))
            } else if (v is FrameLayout) {
                for (i in 0 until v.childCount) tintRecursive(v.getChildAt(i))
            }
        }
        popupSurface?.let { tintRecursive(it) }

        bubbleGlass?.background = makeGlassDrawable(
            p,
            dpf(bubbleDp / 2f),
            listeningGlow = currentState == OverlayState.LISTEN,
        )
        if (currentTrack == null) {
            bubbleArtView?.setColorFilter(p.textPrimary)
        } else {
            bubbleArtView?.clearColorFilter()
        }

        val surfRadius = when (currentState) {
            OverlayState.CARD -> dpf(24f)
            else -> dpf(999f)
        }
        popupSurface?.background = makeGlassDrawable(p, surfRadius)

        matchShimmer?.setLightTheme(p.isLight)
        matchSpinner?.setTint(p.textPrimary, if (p.isLight) Color.parseColor("#331C1917") else Color.parseColor("#47FFFFFF"))
        foundEqView?.setTint(p.textPrimary)
        lyricSweepView?.setStyle(theme)
        lyricHairline?.setColors(p.hairlineTrack, p.lyricActive)

        fun styleChip(tv: TextView?, oval: Boolean = true) {
            tv?.setTextColor(p.textPrimary)
            tv?.background = GradientDrawable().apply {
                shape = if (oval) GradientDrawable.OVAL else GradientDrawable.RECTANGLE
                if (!oval) cornerRadius = dpf(999f)
                setColor(p.chipBg)
                setStroke(dp(1), p.chipBorder)
            }
        }
        styleChip(lyricCloseDot, oval = true)
        styleChip(cardLyricsBtn, oval = false)
        styleChip(cardOpenBtn, oval = true)
        styleChip(cardCloseBtn, oval = true)
        styleChip(cardPrevBtn, oval = true)
        styleChip(cardPlayBtn, oval = true)
        styleChip(cardNextBtn, oval = true)
    }

    private fun setOverlayState(next: OverlayState) {
        if (isDestroyed) return
        currentState = next
        settings = storage.loadSettings()

        paneListen?.visibility = if (next == OverlayState.LISTEN) View.VISIBLE else View.GONE
        paneMatch?.visibility = if (next == OverlayState.MATCH) View.VISIBLE else View.GONE
        paneFound?.visibility = if (next == OverlayState.FOUND) View.VISIBLE else View.GONE
        paneLyrics?.visibility = if (next == OverlayState.LYRICS) View.VISIBLE else View.GONE
        paneCard?.visibility = if (next == OverlayState.CARD) View.VISIBLE else View.GONE
        popupSurface?.visibility = if (next == OverlayState.IDLE) View.GONE else View.VISIBLE

        when (next) {
            OverlayState.IDLE -> {
                rippleView?.setActive(false)
                stopArtSpin()
                val pad = dp(12)
                bubbleArtView?.setPadding(pad, pad, pad, pad)
                bubbleArtView?.scaleType = ImageView.ScaleType.CENTER_INSIDE
                bubbleArtView?.setImageResource(R.drawable.lyricsync_logo_white)
            }
            OverlayState.LISTEN -> {
                rippleView?.setActive(true)
                stopArtSpin()
            }
            OverlayState.MATCH -> {
                rippleView?.setActive(false)
                stopArtSpin()
            }
            OverlayState.FOUND -> {
                rippleView?.setActive(false)
                startArtSpinIfPlaying()
            }
            OverlayState.LYRICS, OverlayState.CARD -> {
                rippleView?.setActive(false)
                startArtSpinIfPlaying()
                lastLineIdx = -1
                syncLyricsUI(currentPositionMs())
            }
        }

        applyThemeToViews()
        layoutForCurrentState()
    }

    /**
     * ZERO `removeAllViews()`! Permanently attached sibling Views simply update FrameLayout.LayoutParams
     * and WindowManager layout parameters safely.
     */
    private fun layoutForCurrentState() {
        val root = rootFrame ?: return
        val cluster = bubbleCluster ?: return
        val surface = popupSurface ?: return
        val lp = wmParams ?: return

        val outerPx = dp(clusterOuterDp)
        val haloPx = dp(bubbleEdgeInsetDp) // 29dp empty space around 54dp bubble
        val bubblePx = dp(bubbleDp)
        val gapPx = dp(10)

        val isIdle = currentState == OverlayState.IDLE
        val isCard = currentState == OverlayState.CARD

        val (surfW, surfH) = when (currentState) {
            OverlayState.IDLE -> 0 to 0
            OverlayState.LISTEN -> dp(128) to dp(40)
            OverlayState.MATCH -> dp(136) to dp(42)
            OverlayState.FOUND -> minOf(dp(218), screenW - dp(88)) to dp(54)
            OverlayState.LYRICS -> minOf(dp(248), screenW - dp(84)) to dp(if (lyricLineCount >= 2) 64 else 50)
            OverlayState.CARD -> minOf(dp(264), screenW - dp(28)) to dp(152)
        }

        val clusterLp = (cluster.layoutParams as? FrameLayout.LayoutParams)
            ?: FrameLayout.LayoutParams(outerPx, outerPx)
        val surfaceLp = (surface.layoutParams as? FrameLayout.LayoutParams)
            ?: FrameLayout.LayoutParams(surfW, surfH)

        // Reset margins
        clusterLp.setMargins(0, 0, 0, 0)
        surfaceLp.setMargins(0, 0, 0, 0)
        clusterLp.width = outerPx
        clusterLp.height = outerPx
        surfaceLp.width = surfW
        surfaceLp.height = surfH

        if (isIdle) {
            clusterLp.gravity = Gravity.TOP or (if (dockedRight) Gravity.END else Gravity.START)
            surface.visibility = View.GONE
        } else if (isCard) {
            // Card drops cleanly BELOW the 54dp bubble
            clusterLp.gravity = Gravity.TOP or (if (dockedRight) Gravity.END else Gravity.START)
            surfaceLp.gravity = Gravity.TOP or (if (dockedRight) Gravity.END else Gravity.START)
            clusterLp.topMargin = 0
            surfaceLp.topMargin = haloPx + bubblePx + gapPx
            if (dockedRight) {
                surfaceLp.rightMargin = haloPx
            } else {
                surfaceLp.leftMargin = haloPx
            }
        } else {
            // Horizontal pill sits directly beside the 54dp bubble!
            val centerYOffset = haloPx + (bubblePx - surfH) / 2
            surfaceLp.topMargin = centerYOffset
            clusterLp.topMargin = 0
            if (dockedRight) {
                clusterLp.gravity = Gravity.TOP or Gravity.END
                surfaceLp.gravity = Gravity.TOP or Gravity.END
                surfaceLp.rightMargin = outerPx - haloPx + gapPx
            } else {
                clusterLp.gravity = Gravity.TOP or Gravity.START
                surfaceLp.gravity = Gravity.TOP or Gravity.START
                surfaceLp.leftMargin = outerPx - haloPx + gapPx
            }
        }

        cluster.layoutParams = clusterLp
        surface.layoutParams = surfaceLp
        lp.gravity = Gravity.TOP or (if (dockedRight) Gravity.END else Gravity.START)
        lp.x = dockedEdgeOffsetX()
        safeUpdateViewLayout(root, lp)
    }

    private fun startListeningFlow() {
        listenJob?.cancel()
        lyricsLoopJob?.cancel()
        currentTrack = null
        currentLyrics = null
        isClockPlaying = true
        lastLineIdx = -1
        setOverlayState(OverlayState.LISTEN)

        listenJob = scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                engine.listenAndRecognize(
                    engine = settings.recognitionEngine,
                    auddApiToken = settings.auddApiToken,
                    onAmplitude = { amp ->
                        if (!isDestroyed) {
                            listenDotView?.post {
                                if (!isDestroyed) listenDotView?.setAmplitude(amp)
                            }
                        }
                    },
                    onPhase = { phase ->
                        val lower = phase.lowercase()
                        if (!isDestroyed && (
                                lower.contains("match") ||
                                    lower.contains("fingerprint") ||
                                    lower.contains("identify") ||
                                    lower.contains("search")
                                )
                        ) {
                            scope.launch {
                                if (!isDestroyed && currentState == OverlayState.LISTEN) {
                                    setOverlayState(OverlayState.MATCH)
                                }
                            }
                        }
                    },
                    maxSeconds = 11,
                    isResync = false,
                )
            }

            if (isDestroyed) return@launch

            when (outcome) {
                is RecognitionOutcome.Matched -> {
                    val track = outcome.track
                    currentTrack = track
                    clockBaseMs = (track.recognizedOffsetSec * 1000.0).toLong().coerceAtLeast(0L)
                    clockAnchorElapsedMs = track.recognizedAnchorElapsedMs
                    isClockPlaying = true
                    runCatching { storage.prependHistoryTrack(track) }

                    foundTitleTv?.text = track.title
                    foundArtistTv?.text = track.artist
                    cardTitleTv?.text = track.title
                    cardArtistTv?.text = track.artist
                    val totalDur = if (track.durationMs > 0L) track.durationMs else 200_000L
                    cardScrubber?.max = totalDur.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    cardTimeTotTv?.text = formatMs(totalDur)
                    cardPlayBtn?.text = "⏸"

                    setOverlayState(OverlayState.FOUND)

                    val rawBmp = withContext(Dispatchers.IO) { downloadSafeBitmap(track.highResArtworkUrl) }
                    if (rawBmp != null && !isDestroyed && currentTrack?.id == track.id) {
                        val circleBmp = toCircularBitmap(rawBmp)
                        if (circleBmp != null) {
                            bubbleArtView?.clearColorFilter()
                            bubbleArtView?.setPadding(dp(7), dp(7), dp(7), dp(7))
                            bubbleArtView?.scaleType = ImageView.ScaleType.CENTER_CROP
                            bubbleArtView?.setImageBitmap(circleBmp)
                        }
                        foundArtView?.setImageBitmap(rawBmp)
                        cardArtView?.setImageBitmap(rawBmp)
                        startArtSpinIfPlaying()
                    }

                    val lStart = SystemClock.elapsedRealtime()
                    val lyricsUpdate = runCatching { lyricsRepo.resolveLyrics(track, settings) }.getOrNull()
                    val win = lyricsUpdate?.winner
                    val remainingHold = (1800L - (SystemClock.elapsedRealtime() - lStart)).coerceAtLeast(0L)
                    if (remainingHold > 0L) delay(remainingHold)

                    if (isDestroyed || currentTrack?.id != track.id) return@launch

                    if (win != null && win.lines.isNotEmpty()) {
                        // Pop-up priority:
                        // 1. Official embedded romanized syllable-synced lyrics (zero latency!)
                        // 2. Fallback romanized lyrics for remaining non-Latin lines
                        // 3. Original lyrics (if already Latin/English or romanization unavailable)
                        // NEVER show English translation in the pop-up overlay.
                        var swappedAny = false
                        val preRomanized = win.lines.map { orig ->
                            val emb = orig.romanized?.trim().orEmpty()
                            if (emb.isNotBlank()) {
                                swappedAny = true
                                LyricsTransformService.buildSyncedRomanizedLine(orig, emb)
                            } else {
                                orig
                            }
                        }
                        val initialLyrics = if (swappedAny) {
                            win.copy(
                                lines = preRomanized,
                                plainText = preRomanized.joinToString("\n") { it.text },
                            )
                        } else {
                            win
                        }
                        currentLyrics = initialLyrics
                        setOverlayState(OverlayState.LYRICS)
                        startLyricsSweepLoop(track, initialLyrics)

                        val needsFallbackRm = win.lines.any { orig ->
                            orig.romanized.isNullOrBlank() &&
                                LyricsTransformService.hasNonLatinScript(orig.text)
                        }
                        if (needsFallbackRm) {
                            scope.launch {
                                val rmLines = runCatching {
                                    transformService.romanize(track.cacheKey, win)
                                }.getOrNull()
                                if (!isDestroyed &&
                                    currentTrack?.id == track.id &&
                                    rmLines != null &&
                                    rmLines.size == win.lines.size &&
                                    rmLines.any { it.isNotBlank() }
                                ) {
                                    val syncedRmLines = win.lines.mapIndexed { idx, orig ->
                                        val rm = orig.romanized?.trim()?.takeIf { it.isNotBlank() }
                                            ?: rmLines[idx].trim()
                                        if (rm.isNotBlank()) {
                                            LyricsTransformService.buildSyncedRomanizedLine(orig, rm)
                                        } else {
                                            orig
                                        }
                                    }
                                    currentLyrics = win.copy(
                                        lines = syncedRmLines,
                                        plainText = syncedRmLines.joinToString("\n") { it.text },
                                    )
                                    lastLineIdx = -1
                                    syncLyricsUI(currentPositionMs())
                                }
                            }
                        }
                    } else {
                        showToastSafe("No lyrics found for ${track.title}")
                    }
                }
                else -> {
                    showToastSafe("Couldn't identify song — tap bubble to try again.")
                    setOverlayState(OverlayState.IDLE)
                }
            }
        }
    }

    private fun startLyricsSweepLoop(track: TrackItem, lyrics: LyricsResult) {
        lyricsLoopJob?.cancel()
        lyricsLoopJob = scope.launch {
            while (isActive && !isDestroyed && currentTrack?.id == track.id) {
                if (!isScrubbing && (currentState == OverlayState.LYRICS || currentState == OverlayState.CARD)) {
                    syncLyricsUI(currentPositionMs())
                }
                delay(36L)
            }
        }
    }

    private fun currentPositionMs(): Long {
        return if (isClockPlaying) {
            (clockBaseMs + (SystemClock.elapsedRealtime() - clockAnchorElapsedMs)).coerceAtLeast(0L)
        } else {
            clockBaseMs.coerceAtLeast(0L)
        }
    }

    private fun syncLyricsUI(posMs: Long) {
        if (isDestroyed) return
        val lyrics = currentLyrics ?: return
        val lines = lyrics.lines
        if (lines.isEmpty()) return

        val trackDur = currentTrack?.durationMs?.takeIf { it > 0L }
            ?: lines.lastOrNull()?.endMs?.takeIf { it > 0L }
            ?: 200_000L
        val clamped = posMs.coerceIn(0L, trackDur)

        val lineIdx = if (lyrics.timingType.isSynced) {
            lines.indexOfLast { it.startMs <= clamped }.coerceIn(0, lines.lastIndex)
        } else {
            ((clamped / 3500L) % lines.size).toInt()
        }

        // Detect active >= 4s instrumental break: show 3 dots ONLY while break is playing, hide immediately after!
        var gapProg: Float? = null
        if (lyrics.timingType.isSynced) {
            val first = lines.first()
            if (first.startMs >= 4000L && clamped < first.startMs) {
                gapProg = (clamped.toFloat() / first.startMs.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
            } else {
                val cur = lines[lineIdx]
                val nextMainIdx = ((lineIdx + 1)..lines.lastIndex).firstOrNull { !lines[it].isBackground }
                if (!cur.isBackground && nextMainIdx != null) {
                    val nextMain = lines[nextMainIdx]
                    val gapStart = if (cur.endMs > cur.startMs) cur.endMs else cur.startMs + 3500L
                    val gapDur = nextMain.startMs - gapStart
                    if (gapDur >= 4000L && clamped >= gapStart && clamped < nextMain.startMs) {
                        gapProg = ((clamped - gapStart).toFloat() / gapDur.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    }
                }
            }
        }

        if (gapProg != null) {
            lastLineIdx = -1
            lyricSweepView?.setInstrumentalDots(gapProg)
        } else {
            val activeLine = lines[lineIdx]
            if (lineIdx != lastLineIdx) {
                lastLineIdx = lineIdx
                lyricSweepView?.setLyricLine(activeLine, clamped)
            } else {
                lyricSweepView?.updatePosition(clamped)
            }
        }

        val overallFrac = (clamped.toFloat() / trackDur.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
        lyricHairline?.setProgress(overallFrac)
        if (!isScrubbing) {
            cardScrubber?.max = trackDur.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            cardScrubber?.progress = clamped.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }
        cardTimeCurTv?.text = formatMs(clamped)
        cardTimeTotTv?.text = formatMs(trackDur)
    }

    private fun toggleOverlayClock() {
        val nowPos = currentPositionMs()
        isClockPlaying = !isClockPlaying
        clockBaseMs = nowPos
        clockAnchorElapsedMs = SystemClock.elapsedRealtime()
        cardPlayBtn?.text = if (isClockPlaying) "⏸" else "▶"
        if (isClockPlaying) startArtSpinIfPlaying() else pauseArtSpin()
    }

    private fun jumpLine(delta: Int) {
        val lines = currentLyrics?.lines ?: return
        if (lines.isEmpty()) return
        val nextIdx = (lastLineIdx + delta).coerceIn(0, lines.lastIndex)
        clockBaseMs = lines[nextIdx].startMs
        clockAnchorElapsedMs = SystemClock.elapsedRealtime()
        lastLineIdx = -1
        syncLyricsUI(clockBaseMs)
    }

    private fun startArtSpinIfPlaying() {
        val img = bubbleArtView ?: return
        runCatching {
            if (artSpinAnimator == null) {
                artSpinAnimator = ObjectAnimator.ofFloat(img, View.ROTATION, 0f, 360f).apply {
                    duration = 14_000L
                    repeatCount = ObjectAnimator.INFINITE
                    interpolator = LinearInterpolator()
                }
            }
            if (isClockPlaying) {
                if (artSpinAnimator?.isPaused == true) artSpinAnimator?.resume()
                else if (artSpinAnimator?.isRunning != true) artSpinAnimator?.start()
            }
        }
    }

    private fun pauseArtSpin() {
        runCatching { artSpinAnimator?.pause() }
    }

    private fun stopArtSpin() {
        runCatching {
            artSpinAnimator?.cancel()
            bubbleArtView?.rotation = 0f
        }
    }

    private fun openFullTrackAndClose() {
        val track = currentTrack
        val posSec = currentPositionMs() / 1000.0
        if (track != null) {
            val updated = track.copy(
                recognizedOffsetSec = posSec,
                recognizedAnchorElapsedMs = SystemClock.elapsedRealtime(),
            )
            runCatching { startActivity(AutoSyncService.buildOpenTrackIntent(this, updated)) }
        } else {
            runCatching {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                )
            }
        }
        stopSelfCleanly()
    }

    private fun downloadSafeBitmap(url: String): Bitmap? {
        if (url.isBlank()) return null
        return runCatching {
            val bytes = URL(url).openStream().use { it.readBytes() }
            if (bytes.isEmpty()) return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 256 || bounds.outHeight / sample > 256) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull()
    }

    private fun toCircularBitmap(raw: Bitmap): Bitmap? {
        return runCatching {
            val size = minOf(raw.width, raw.height)
            if (size <= 0) return@runCatching null
            val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val rect = Rect(0, 0, size, size)
            canvas.drawOval(RectF(rect), paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            val left = (raw.width - size) / 2
            val top = (raw.height - size) / 2
            canvas.drawBitmap(raw, Rect(left, top, left + size, top + size), rect, paint)
            out
        }.getOrNull()
    }

    private fun safeUpdateViewLayout(view: View, lp: WindowManager.LayoutParams) {
        if (isDestroyed || !view.isAttachedToWindow) return
        runCatching { wm.updateViewLayout(view, lp) }
    }

    private fun showToastSafe(msg: String) {
        runCatching { Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show() }
    }

    private fun formatMs(ms: Long): String {
        val s = (ms / 1000L).coerceAtLeast(0L)
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }

    private fun buildForegroundNotif(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shazam_tile)
            .setContentTitle("LyricSync Pop-Up")
            .setContentText("Floating Liquid Glass lyrics ready over other apps")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Pop-Up LyricSync", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun stopSelfCleanly() {
        isActive = false
        isDestroyed = true
        listenJob?.cancel()
        lyricsLoopJob?.cancel()
        runCatching { snapAnimator?.cancel() }
        stopArtSpin()
        rootFrame?.let { runCatching { wm.removeView(it) } }
        rootFrame = null
        closeTargetRoot?.let { runCatching { wm.removeView(it) } }
        closeTargetRoot = null
        closeTargetPill = null
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        isActive = false
        isDestroyed = true
        listenJob?.cancel()
        lyricsLoopJob?.cancel()
        runCatching { snapAnimator?.cancel() }
        stopArtSpin()
        rootFrame?.let { runCatching { wm.removeView(it) } }
        rootFrame = null
        closeTargetRoot?.let { runCatching { wm.removeView(it) } }
        closeTargetRoot = null
        closeTargetPill = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.lyric.sync.action.START_POPUP"
        const val ACTION_STOP = "com.lyric.sync.action.STOP_POPUP"
        private const val CHANNEL_ID = "lyricsync_popup"
        private const val NOTIF_ID = 4201

        @Volatile
        var isActive: Boolean = false
            private set

        fun start(context: Context): Boolean {
            return try {
                val intent = Intent(context, PopupOverlayService::class.java).apply { action = ACTION_START }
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
    }
}
