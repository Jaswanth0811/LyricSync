package com.shazam.clone.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * Draws the iconic interlocking S-chain Shazam emblem at any size with crisp proportions.
 */
@Composable
fun ShazamLogoMark(
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    shadowColor: Color = Color(0x33000000),
    showShadow: Boolean = false,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val s = minOf(w, h)
        val strokeW = s * 0.145f

        fun scalePt(x: Float, y: Float): Offset =
            Offset((x / 100f) * s + (w - s) / 2f, (y / 100f) * s + (h - s) / 2f)

        val upperLink = Path().apply {
            val p0 = scalePt(39f, 57f)
            val p1 = scalePt(57f, 39f)
            val c1 = scalePt(65f, 31f)
            val c2 = scalePt(65f, 19f)
            val p2 = scalePt(55f, 13f)
            val c3 = scalePt(47f, 8f)
            val c4 = scalePt(37f, 10f)
            val p3 = scalePt(30f, 17f)
            val p4 = scalePt(22f, 25f)
            moveTo(p0.x, p0.y)
            lineTo(p1.x, p1.y)
            cubicTo(c1.x, c1.y, c2.x, c2.y, p2.x, p2.y)
            cubicTo(c3.x, c3.y, c4.x, c4.y, p3.x, p3.y)
            lineTo(p4.x, p4.y)
        }

        val lowerLink = Path().apply {
            val p0 = scalePt(61f, 43f)
            val p1 = scalePt(43f, 61f)
            val c1 = scalePt(35f, 69f)
            val c2 = scalePt(35f, 81f)
            val p2 = scalePt(45f, 87f)
            val c3 = scalePt(53f, 92f)
            val c4 = scalePt(63f, 90f)
            val p3 = scalePt(70f, 83f)
            val p4 = scalePt(78f, 75f)
            moveTo(p0.x, p0.y)
            lineTo(p1.x, p1.y)
            cubicTo(c1.x, c1.y, c2.x, c2.y, p2.x, p2.y)
            cubicTo(c3.x, c3.y, c4.x, c4.y, p3.x, p3.y)
            lineTo(p4.x, p4.y)
        }

        val mainStroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (showShadow) {
            drawContext.canvas.save()
            drawContext.canvas.translate(0f, s * 0.03f)
            drawPath(upperLink, color = shadowColor, style = mainStroke)
            drawPath(lowerLink, color = shadowColor, style = mainStroke)
            drawContext.canvas.restore()
        }
        drawPath(upperLink, color = color, style = mainStroke)
        drawPath(lowerLink, color = color, style = mainStroke)
    }
}
