package com.shazam.clone.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shazam.clone.R
import com.shazam.clone.model.ListeningState

/**
 * Exact Screenshot 4 jewel-like Liquid Glass LyricSync button:
 * - Double thick concentric translucent glass rings
 * - Glossy sky-cyan -> electric blue -> periwinkle violet sphere
 * - Curved luminous top dome highlight + bottom violet inner glow
 * - Crisp white LyricSync logo floating centered inside
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShazamButton(
    listeningState: ListeningState,
    amplitude: Float,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 208.dp,
) {
    val isActive = listeningState == ListeningState.LISTENING ||
        listeningState == ListeningState.SEARCHING ||
        listeningState == ListeningState.EXPANDING

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val infinite = rememberInfiniteTransition(label = "lyricsync_pulse")
    val idleBreath by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.032f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "idle_breath",
    )
    val ripple1 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1750, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ripple1",
    )
    val ripple2 by infinite.animateFloat(
        initialValue = 0.33f,
        targetValue = 1.33f,
        animationSpec = infiniteRepeatable(
            animation = tween(1750, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ripple2",
    )
    val ripple3 by infinite.animateFloat(
        initialValue = 0.66f,
        targetValue = 1.66f,
        animationSpec = infiniteRepeatable(
            animation = tween(1750, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ripple3",
    )
    val listenPulse by infinite.animateFloat(
        initialValue = 0.985f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "listen_pulse",
    )

    val ampBoost by animateFloatAsState(
        targetValue = if (isActive) amplitude.coerceIn(0f, 1f) else 0f,
        animationSpec = spring(stiffness = 380f),
        label = "amp_boost",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(stiffness = 500f),
        label = "press_scale",
    )

    val orbScale = when {
        isActive -> (listenPulse + ampBoost * 0.14f) * pressScale
        else -> idleBreath * pressScale
    }

    Box(
        modifier = modifier.size(buttonSize * 1.88f),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = buttonSize.toPx() / 2f

            // Ambient soft sphere halo
            val haloRadius = baseRadius * (if (isActive) 1.88f + ampBoost * 0.25f else 1.56f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x5539B8FF),
                        Color(0x285B5CFF),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = haloRadius,
                ),
                radius = haloRadius,
                center = center,
            )

            // Double thick concentric translucent Liquid Glass rings (exact Screenshot 4!)
            val innerRingR = baseRadius * 1.13f
            val outerRingR = baseRadius * 1.30f

            // Inner ring cushion + crisp specular edge
            drawCircle(
                color = Color(0x18FFFFFF),
                radius = innerRingR,
                center = center,
                style = Stroke(width = baseRadius * 0.11f),
            )
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0x6EFFFFFF), Color(0x1CFFFFFF), Color(0x4CFFFFFF)),
                    start = Offset(center.x - innerRingR, center.y - innerRingR),
                    end = Offset(center.x + innerRingR, center.y + innerRingR),
                ),
                radius = innerRingR + baseRadius * 0.055f,
                center = center,
                style = Stroke(width = 2.2f),
            )

            // Outer thick glass halo ring
            drawCircle(
                color = Color(0x12FFFFFF),
                radius = outerRingR,
                center = center,
                style = Stroke(width = baseRadius * 0.09f),
            )
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0x52FFFFFF), Color(0x12FFFFFF), Color(0x38FFFFFF)),
                    start = Offset(center.x - outerRingR, center.y - outerRingR),
                    end = Offset(center.x + outerRingR, center.y + outerRingR),
                ),
                radius = outerRingR + baseRadius * 0.045f,
                center = center,
                style = Stroke(width = 1.8f),
            )

            // Reactive expanding listening waves when actively listening
            if (isActive) {
                listOf(ripple1, ripple2, ripple3).forEachIndexed { idx, rawT ->
                    val t = rawT % 1f
                    val r = baseRadius + t * baseRadius * (1.0f + ampBoost * 0.25f)
                    val alpha = (1f - t) * (0.58f + ampBoost * 0.25f)
                    val ringColor = if (idx % 2 == 0) GlassPalette.AccentCyan else GlassPalette.AccentViolet
                    drawCircle(
                        color = ringColor.copy(alpha = alpha * 0.55f),
                        radius = r,
                        center = center,
                        style = Stroke(width = 3f + (1f - t) * 4f),
                    )
                }
            }
        }

        // Jewel-like curved theme-color orb matching Screenshot 4
        Box(
            modifier = Modifier
                .size(buttonSize)
                .scale(orbScale)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onTap,
                    onLongClick = onLongPress,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension / 2f

                // Main cyan -> electric blue -> periwinkle violet gradient body
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF42DCFF),
                            Color(0xFF28A4FF),
                            Color(0xFF427AFF),
                            Color(0xFF7B6BFF),
                        ),
                        start = Offset(size.width * 0.12f, size.height * 0.08f),
                        end = Offset(size.width * 0.9f, size.height * 0.95f),
                    ),
                    radius = r,
                    center = center,
                )

                // Soft glowing bottom-right violet bounce inside the sphere
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0x889984FF),
                            Color.Transparent,
                        ),
                        center = Offset(center.x + r * 0.35f, center.y + r * 0.45f),
                        radius = r * 0.85f,
                    ),
                    radius = r * 0.98f,
                    center = center,
                )

                // Curved glossy top dome reflection (signature Liquid Glass sphere!)
                drawOval(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.56f),
                            Color.White.copy(alpha = 0.14f),
                            Color.Transparent,
                        ),
                        startY = center.y - r * 0.92f,
                        endY = center.y + r * 0.05f,
                    ),
                    topLeft = Offset(center.x - r * 0.72f, center.y - r * 0.90f),
                    size = androidx.compose.ui.geometry.Size(r * 1.44f, r * 0.88f),
                )

                // Bright thick specular glass rim around the sphere
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.92f),
                            Color(0x66A8EEFF),
                            Color(0x33776BFF),
                            Color.White.copy(alpha = 0.78f),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height),
                    ),
                    radius = r - 2.5f,
                    center = center,
                    style = Stroke(width = if (isActive) 6.5f else 5f),
                )
            }

            // Crisp luminous white LyricSync logo mark
            Image(
                painter = painterResource(id = R.drawable.lyricsync_logo_white),
                contentDescription = "LyricSync",
                modifier = Modifier.size(buttonSize * 0.68f),
            )
        }
    }
}
