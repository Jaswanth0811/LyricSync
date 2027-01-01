package com.shazam.clone.service

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.LinearInterpolator
import com.shazam.clone.model.LyricLine
import com.shazam.clone.model.LyricWord
import com.shazam.clone.model.PopupGlassTheme
import kotlin.math.max
import kotlin.math.sin

/**
 * 3 concentric Shazam-style translucent blue ripples shown ONLY during LISTENING.
 * Zero idle pulse ring, matching `Shazam_Liquid_Glass_Overlay-hoeg2a.html`.
 */
class ShazamRippleView(context: Context) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private var phase = 0f
    private var active = false

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2100L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = (it.animatedValue as? Float) ?: 0f
            if (active && isAttachedToWindow) invalidate()
        }
    }

    fun setActive(enabled: Boolean) {
        if (active == enabled) return
        active = enabled
        if (active && isAttachedToWindow) {
            runCatching { if (!animator.isRunning) animator.start() }
        } else {
            runCatching { animator.cancel() }
            phase = 0f
        }
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (active) runCatching { if (!animator.isRunning) animator.start() }
    }

    override fun onDetachedFromWindow() {
        runCatching { animator.cancel() }
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (!active || width <= 0 || height <= 0) return
        val cx = width / 2f
        val cy = height / 2f
        val startR = 27f * density
        val maxExpand = (minOf(width, height) / 2f - startR - 2f * density).coerceAtLeast(18f * density)

        for (i in 0 until 3) {
            val offset = i / 3f
            val t = (phase + offset) % 1f
            // Ease-out curve matching cubic-bezier(0.22, 1, 0.36, 1)
            val eased = 1f - (1f - t) * (1f - t) * (1f - t)
            val r = startR + eased * maxExpand
            val alpha = ((1f - eased) * 0.72f * 255f).toInt().coerceIn(0, 255)
            val fillAlpha = ((1f - eased) * 0.16f * 255f).toInt().coerceIn(0, 255)

            fillPaint.color = Color.argb(fillAlpha, 96, 165, 250)
            canvas.drawCircle(cx, cy, r, fillPaint)

            ringPaint.color = Color.argb(alpha, 147, 197, 253)
            canvas.drawCircle(cx, cy, r, ringPaint)
        }
    }
}

/**
 * Subtle pulsing blue-violet dot for the compact "Listening…" capsule.
 */
class ListeningDotView(context: Context) : View(context) {
    private val density = context.resources.displayMetrics.density
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f
    private var ampBoost = 0f

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1100L
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener {
            t = (it.animatedValue as? Float) ?: 0f
            if (isAttachedToWindow && visibility == VISIBLE) invalidate()
        }
    }

    fun setAmplitude(amp: Float) {
        ampBoost = amp.coerceIn(0f, 1f)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        runCatching { if (!animator.isRunning) animator.start() }
    }

    override fun onDetachedFromWindow() {
        runCatching { animator.cancel() }
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 1 && h > 1) {
            dotPaint.shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                Color.parseColor("#60A5FA"),
                Color.parseColor("#A78BFA"),
                Shader.TileMode.CLAMP,
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val cx = width / 2f
        val cy = height / 2f
        val scale = 0.85f + 0.35f * t + 0.25f * ampBoost
        val baseR = 3.5f * density
        val glowAlpha = ((0.30f + 0.35f * t + 0.25f * ampBoost) * 255f).toInt().coerceIn(0, 255)
        glowPaint.color = Color.argb(glowAlpha, 96, 165, 250)
        canvas.drawCircle(cx, cy, baseR * scale * 1.9f, glowPaint)
        canvas.drawCircle(cx, cy, baseR * scale, dotPaint)
    }
}

/**
 * Rotating partial arc spinner for the compact "Identifying…" capsule.
 */
class SpinArcView(context: Context) : View(context) {
    private val density = context.resources.displayMetrics.density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.9f * density
        color = Color.parseColor("#47FFFFFF")
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.9f * density
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }
    private val rect = RectF()
    private var angle = 0f

    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 850L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            angle = (it.animatedValue as? Float) ?: 0f
            if (isAttachedToWindow && visibility == VISIBLE) invalidate()
        }
    }

    fun setTint(color: Int, trackColor: Int) {
        arcPaint.color = color
        trackPaint.color = trackColor
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        runCatching { if (!animator.isRunning) animator.start() }
    }

    override fun onDetachedFromWindow() {
        runCatching { animator.cancel() }
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val pad = 2f * density
        rect.set(pad, pad, width - pad, height - pad)
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        canvas.drawArc(rect, angle, 95f, false, arcPaint)
    }
}

/**
 * Diagonal translucent white shimmer sweep across the "Identifying…" capsule background.
 */
class ShimmerSweepView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var progress = -0.6f
    private var lightTint = false

    private val animator = ValueAnimator.ofFloat(-0.6f, 1.6f).apply {
        duration = 1350L
        repeatCount = ValueAnimator.INFINITE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener {
            progress = (it.animatedValue as? Float) ?: 0f
            if (isAttachedToWindow && visibility == VISIBLE) invalidate()
        }
    }

    fun setLightTheme(light: Boolean) {
        lightTint = light
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        runCatching { if (!animator.isRunning) animator.start() }
    }

    override fun onDetachedFromWindow() {
        runCatching { animator.cancel() }
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 2f || h <= 2f) return
        val beamW = (w * 0.55f).coerceAtLeast(2f)
        val left = progress * w - beamW / 2f
        val peak = if (lightTint) Color.parseColor("#66FFFFFF") else Color.parseColor("#47FFFFFF")
        if (left.isFinite() && beamW.isFinite()) {
            paint.shader = LinearGradient(
                left, 0f, left + beamW, h * 0.25f,
                intArrayOf(Color.TRANSPARENT, peak, Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, h, paint)
        }
    }
}

/**
 * 3-bar bouncing mini equalizer for the FOUND capsule.
 */
class MiniEqView(context: Context) : View(context) {
    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val rect = RectF()
    private val heights = floatArrayOf(0.50f, 0.96f, 0.68f)
    private val offsets = floatArrayOf(0f, 1.3f, 2.5f)
    private var t = 0f

    private val animator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
        duration = 900L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            t = (it.animatedValue as? Float) ?: 0f
            if (isAttachedToWindow && visibility == VISIBLE) invalidate()
        }
    }

    fun setTint(color: Int) {
        paint.color = color
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        runCatching { if (!animator.isRunning) animator.start() }
    }

    override fun onDetachedFromWindow() {
        runCatching { animator.cancel() }
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val barW = 2.5f * density
        val gap = 2.5f * density
        val totalW = 3 * barW + 2 * gap
        val startX = (w - totalW) / 2f
        val r = barW / 2f

        for (i in 0 until 3) {
            val wave = 0.42f + 0.58f * ((sin((t + offsets[i]).toDouble()) + 1.0) / 2.0).toFloat()
            val bh = (h * heights[i] * wave).coerceIn(3f * density, h)
            val x = startX + i * (barW + gap)
            rect.set(x, h - bh, x + barW, h)
            canvas.drawRoundRect(rect, r, r, paint)
        }
    }
}

/**
 * 2dp hairline progress bar along the bottom edge of the horizontal LYRICS pill.
 */
class HairlineProgressView(context: Context) : View(context) {
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38FFFFFF") }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val rect = RectF()
    private var frac = 0f

    fun setColors(track: Int, fill: Int) {
        trackPaint.color = track
        fillPaint.color = fill
        invalidate()
    }

    fun setProgress(value: Float) {
        val next = value.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        if (kotlin.math.abs(next - frac) > 0.002f) {
            frac = next
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, trackPaint)
        if (frac > 0.004f) {
            rect.set(0f, 0f, (w * frac).coerceAtLeast(h), h)
            canvas.drawRoundRect(rect, r, r, fillPaint)
        }
    }
}

/**
 * Hardened single-line syllable-by-syllable sweep renderer for the Liquid Glass horizontal LYRICS pill.
 * - Uses TypedValue.applyDimension (no deprecated scaledDensity)
 * - Strictly guards LinearGradient width > 1f & finite coordinates to prevent Skia/Android crashes
 * - Avoids requestLayout() inside tight 32ms loops so overlay never churns WindowManager
 * - Renders 3 sequential countdown dots (`•••`) ONLY when actively inside a >= 4s instrumental break;
 *   returns immediately to crisp lyric sweep when vocals resume.
 */
class SyllableSweepTextView(context: Context) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var theme: PopupGlassTheme = PopupGlassTheme.SMOKY
    private var currentLine: LyricLine? = null
    private var tokens: List<RenderToken> = emptyList()
    private var positionMs: Long = 0L
    private var instrumentalProgress: Float? = null
    private var spaceW: Float = 4f * density

    // Cached 1- or 2-line layout (recomputed only when line, width, or font changes)
    private var cachedMaxW: Float = -1f
    private var cachedRows: List<List<RenderToken>> = emptyList()
    private var cachedFontSp: Float = 13f
    private var cachedSpaceW: Float = 4f * density
    private var lastReportedLineCount: Int = 1

    /** Invoked asynchronously on the main thread when the rendered line count switches between 1 and 2. */
    var onLineCountChanged: ((Int) -> Unit)? = null

    private data class RenderToken(
        val text: String,
        val startMs: Long,
        val endMs: Long,
        val trailingSpace: Boolean,
        val width: Float,
    )

    init {
        setTextSizeSp(13f)
    }

    fun setStyle(theme: PopupGlassTheme) {
        this.theme = theme
        setTextSizeSp(13f)
        if (currentLine != null) {
            tokens = buildTokens(currentLine)
            invalidateLayoutCache()
        }
        invalidate()
    }

    fun setTextSizeSp(sp: Float) {
        val px = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            sp,
            resources.displayMetrics,
        )
        basePaint.textSize = px
        fillPaint.textSize = px
        spaceW = basePaint.measureText(" ").coerceAtLeast(3f * density)
    }

    private fun invalidateLayoutCache() {
        cachedMaxW = -1f
        cachedRows = emptyList()
    }

    private fun reportLineCountIfChanged(count: Int) {
        val clamped = count.coerceIn(1, 2)
        if (clamped != lastReportedLineCount) {
            lastReportedLineCount = clamped
            post { onLineCountChanged?.invoke(clamped) }
        }
    }

    fun setLyricLine(line: LyricLine?, posMs: Long) {
        instrumentalProgress = null
        positionMs = posMs
        if (line != currentLine) {
            currentLine = line
            setTextSizeSp(13f)
            tokens = buildTokens(line)
            invalidateLayoutCache()
        }
        invalidate()
    }

    fun setInstrumentalDots(progress: Float) {
        instrumentalProgress = progress.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        reportLineCountIfChanged(1)
        invalidate()
    }

    fun updatePosition(posMs: Long) {
        instrumentalProgress = null
        positionMs = posMs
        invalidate()
    }

    private fun buildTokens(line: LyricLine?): List<RenderToken> {
        if (line == null || line.text.isBlank()) return emptyList()
        if (line.words.isNotEmpty()) {
            return line.words.mapIndexedNotNull { idx, w: LyricWord ->
                val raw = w.text
                val hasTrail = raw.endsWith(" ")
                val clean = raw.trimEnd()
                if (clean.isEmpty()) return@mapIndexedNotNull null
                val measured = basePaint.measureText(clean).takeIf { it.isFinite() && it > 0f } ?: return@mapIndexedNotNull null
                RenderToken(
                    text = clean,
                    startMs = w.startMs,
                    endMs = max(w.endMs, w.startMs + 60L),
                    trailingSpace = hasTrail && idx < line.words.lastIndex,
                    width = measured,
                )
            }
        }

        val words = line.text.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val totalDur = (line.endMs - line.startMs).coerceAtLeast(1200L)
        val totalChars = words.sumOf { it.length }.coerceAtLeast(1)
        var cursor = line.startMs
        return words.mapIndexedNotNull { idx, word ->
            val measured = basePaint.measureText(word).takeIf { it.isFinite() && it > 0f } ?: return@mapIndexedNotNull null
            val slice = (totalDur * word.length.toFloat() / totalChars.toFloat()).toLong().coerceAtLeast(120L)
            val s = cursor
            val e = if (idx == words.lastIndex) line.startMs + totalDur else (cursor + slice)
            cursor = e
            RenderToken(
                text = word,
                startMs = s,
                endMs = max(e, s + 80L),
                trailingSpace = idx < words.lastIndex,
                width = measured,
            )
        }
    }

    private fun rowWidth(row: List<RenderToken>, spW: Float): Float {
        if (row.isEmpty()) return 0f
        var sum = 0f
        for (i in row.indices) {
            sum += row[i].width
            if (i < row.lastIndex && row[i].trailingSpace) sum += spW
        }
        return sum
    }

    /**
     * Groups syllable tokens belonging to the same word so 2-line wrapping only breaks at word boundaries.
     */
    private fun groupIntoWordIndices(list: List<RenderToken>): List<IntRange> {
        val groups = mutableListOf<IntRange>()
        var start = 0
        for (i in list.indices) {
            if (list[i].trailingSpace || i == list.lastIndex) {
                groups.add(start..i)
                start = i + 1
            }
        }
        return groups
    }

    private fun buildLayoutForWidth(maxW: Float): List<List<RenderToken>> {
        if (tokens.isEmpty()) return emptyList()
        if (kotlin.math.abs(maxW - cachedMaxW) < 1f && cachedRows.isNotEmpty()) {
            setTextSizeSp(cachedFontSp)
            return cachedRows
        }

        val scaleOptions = floatArrayOf(13f, 12f, 11.2f, 10.5f)
        // First try single line at default 13sp
        setTextSizeSp(13f)
        val baseMeasured = buildTokens(currentLine)
        val singleW = rowWidth(baseMeasured, spaceW)
        if (singleW <= maxW || baseMeasured.size <= 1) {
            cachedMaxW = maxW
            cachedFontSp = 13f
            cachedSpaceW = spaceW
            cachedRows = listOf(baseMeasured)
            reportLineCountIfChanged(1)
            return cachedRows
        }

        // Doesn't fit on 1 line -> wrap into 2 balanced word-boundary lines!
        val wordGroups = groupIntoWordIndices(baseMeasured)
        if (wordGroups.size <= 1) {
            // Single unbreakable word: keep 1 line
            cachedMaxW = maxW
            cachedFontSp = 13f
            cachedSpaceW = spaceW
            cachedRows = listOf(baseMeasured)
            reportLineCountIfChanged(1)
            return cachedRows
        }

        var chosenFont = 13f
        var chosenRows: List<List<RenderToken>> = emptyList()
        var chosenSpace = spaceW

        for (sp in scaleOptions) {
            setTextSizeSp(sp)
            val measured = buildTokens(currentLine)
            val groups = groupIntoWordIndices(measured)
            if (groups.size <= 1) continue

            var bestRows: List<List<RenderToken>>? = null
            var bestMaxRowW = Float.MAX_VALUE
            for (splitWordIdx in 1 until groups.size) {
                val r1End = groups[splitWordIdx - 1].last
                val r1 = measured.subList(0, r1End + 1)
                val r2 = measured.subList(r1End + 1, measured.size)
                val w1 = rowWidth(r1, spaceW)
                val w2 = rowWidth(r2, spaceW)
                val maxRowW = max(w1, w2)
                if (maxRowW < bestMaxRowW) {
                    bestMaxRowW = maxRowW
                    bestRows = listOf(r1, r2)
                }
            }

            if (bestRows != null) {
                chosenFont = sp
                chosenRows = bestRows
                chosenSpace = spaceW
                if (bestMaxRowW <= maxW) break
            }
        }

        setTextSizeSp(chosenFont)
        cachedMaxW = maxW
        cachedFontSp = chosenFont
        cachedSpaceW = chosenSpace
        cachedRows = chosenRows.ifEmpty { listOf(baseMeasured) }
        reportLineCountIfChanged(cachedRows.size)
        return cachedRows
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return

        // 1. Active instrumental break dots (ONLY drawn when instrumentalProgress != null)
        val dotProg = instrumentalProgress
        if (dotProg != null) {
            val cy = height / 2f
            val baseR = 4.2f * density
            val gap = 7.5f * density
            val startX = paddingLeft + baseR + 2f * density
            val rgb = if (theme == PopupGlassTheme.PEARL) Triple(28, 25, 23) else Triple(255, 255, 255)
            for (i in 0 until 3) {
                val segS = i / 3f
                val segE = (i + 1) / 3f
                val f = ((dotProg - segS) / (segE - segS)).coerceIn(0f, 1f)
                val isFilling = dotProg >= segS && dotProg < segE
                val alpha = ((0.30f + 0.70f * f) * 255f).toInt().coerceIn(0, 255)
                dotPaint.color = Color.argb(alpha, rgb.first, rgb.second, rgb.third)
                val r = if (isFilling) baseR * 1.15f else baseR
                canvas.drawCircle(startX + i * (baseR * 2f + gap), cy, r, dotPaint)
            }
            return
        }

        if (tokens.isEmpty()) return
        val maxW = (width - paddingLeft - paddingRight).toFloat()
        if (maxW <= 12f) return

        val (activeCol, dimCol) = when (theme) {
            PopupGlassTheme.SMOKY -> Color.WHITE to Color.parseColor("#75FFFFFF")
            PopupGlassTheme.SLATE -> Color.parseColor("#E0F2FE") to Color.parseColor("#61FFFFFF")
            PopupGlassTheme.PEARL -> Color.parseColor("#1D4ED8") to Color.parseColor("#471C1917")
        }
        basePaint.color = dimCol

        val rows = buildLayoutForWidth(maxW)
        if (rows.isEmpty()) return

        val fm = basePaint.fontMetrics
        val lineH = (fm.descent - fm.ascent)
        val rowGap = if (rows.size > 1) 2.5f * density else 0f
        val blockH = lineH * rows.size + rowGap * (rows.size - 1)
        val topY = (height - blockH) / 2f

        canvas.save()
        canvas.clipRect(paddingLeft.toFloat(), 0f, (width - paddingRight).toFloat(), height.toFloat())

        for (rIdx in rows.indices) {
            val row = rows[rIdx]
            val rW = rowWidth(row, cachedSpaceW)
            val baselineY = topY + rIdx * (lineH + rowGap) - fm.ascent

            // Only scroll horizontally if even a 2-line split at 10.5sp still exceeds maxW
            var activeCenterX = 0f
            var cursorX = 0f
            for (i in row.indices) {
                val tok = row[i]
                if (positionMs in tok.startMs..tok.endMs) activeCenterX = cursorX + tok.width / 2f
                else if (positionMs > tok.endMs) activeCenterX = cursorX + tok.width
                cursorX += tok.width + if (i < row.lastIndex && tok.trailingSpace) cachedSpaceW else 0f
            }
            val scrollX = if (rW > maxW) {
                (activeCenterX - maxW * 0.42f).coerceIn(0f, rW - maxW)
            } else 0f

            var x = paddingLeft.toFloat() - scrollX
            for (i in row.indices) {
                val tok = row[i]
                val tokW = tok.width
                val nextX = x + tokW + if (i < row.lastIndex && tok.trailingSpace) cachedSpaceW else 0f
                if (nextX < 0f) {
                    x = nextX
                    continue
                }
                if (x > width.toFloat()) break

                val isBefore = positionMs <= tok.startMs
                val isDone = positionMs >= tok.endMs
                val isActive = !isBefore && !isDone
                val fillFrac = when {
                    isBefore -> 0f
                    isDone -> 1f
                    else -> ((positionMs - tok.startMs).toFloat() / max(1L, tok.endMs - tok.startMs).toFloat())
                        .takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                }

                canvas.save()
                if (isActive && tokW.isFinite() && tokW > 1f) {
                    canvas.translate(0f, -0.7f * density)
                    canvas.scale(1.035f, 1.035f, x + tokW / 2f, baselineY)
                }

                if (fillFrac <= 0.01f) {
                    fillPaint.shader = null
                    canvas.drawText(tok.text, x, baselineY, basePaint)
                } else if (fillFrac >= 0.99f || tokW <= 1.5f || !x.isFinite() || !tokW.isFinite()) {
                    fillPaint.shader = null
                    fillPaint.color = activeCol
                    canvas.drawText(tok.text, x, baselineY, fillPaint)
                } else {
                    canvas.drawText(tok.text, x, baselineY, basePaint)
                    fillPaint.shader = null
                    fillPaint.color = activeCol
                    val clipRight = (x + tokW * fillFrac).coerceIn(x, x + tokW)
                    canvas.save()
                    canvas.clipRect(x, 0f, clipRight, height.toFloat())
                    canvas.drawText(tok.text, x, baselineY, fillPaint)
                    canvas.restore()
                }
                canvas.restore()

                x = nextX
            }
        }
        canvas.restore()
    }
}
