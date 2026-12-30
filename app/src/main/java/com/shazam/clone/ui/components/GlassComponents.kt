package com.shazam.clone.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.shazam.clone.model.TrackItem
import com.shazam.clone.ui.AppScreen
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource

/**
 * Live user-adjustable iOS Liquid Glass blur radius in dp (0f = crystal clear, 40f = heavy frost).
 */
val LocalGlassBlur = compositionLocalOf { 24f }

/**
 * Optional HazeState representing the sibling layer directly behind glass surfaces.
 */
val LocalHazeState = compositionLocalOf<HazeState?> { null }

object GlassPalette {
    val AccentCyan = Color(0xFF42D6FF)
    val AccentSky = Color(0xFF72DAFF)
    val AccentBlue = Color(0xFF2186FF)
    val AccentViolet = Color(0xFF6B5BFF)
    val LiveGreen = Color(0xFF48F092)
    val LiveGreenDeep = Color(0xFF22B862)
    val BookmarkCyan = Color(0xFF49C8FF)
    val Obsidian = Color(0xFF070E22)

    val CardFill = Brush.verticalGradient(
        listOf(Color(0x28FFFFFF), Color(0x16FFFFFF), Color(0x12FFFFFF))
    )
    val CardFillDark = Brush.verticalGradient(
        listOf(Color(0x22FFFFFF), Color(0x10FFFFFF), Color(0x0BFFFFFF))
    )
    val CardRim = Brush.linearGradient(
        listOf(
            Color(0x6EFFFFFF),
            Color(0x24FFFFFF),
            Color(0x14FFFFFF),
            Color(0x46FFFFFF),
        )
    )
    val SoftRim = Brush.linearGradient(
        listOf(
            Color(0x5CFFFFFF),
            Color(0x1CFFFFFF),
            Color(0x10FFFFFF),
            Color(0x38FFFFFF),
        )
    )
    val StrongGlassFill = Brush.verticalGradient(
        listOf(Color(0x34FFFFFF), Color(0x1CFFFFFF), Color(0x14FFFFFF))
    )
    val WhitePillFill = Brush.verticalGradient(
        listOf(Color(0xFFFFFFFF), Color(0xFFE7EFF7), Color(0xFFDCE6F2))
    )
    val DockFill = Brush.verticalGradient(
        listOf(Color(0x401E2948), Color(0x52121A30), Color(0x5E0C1224))
    )
    val DockActivePill = Brush.verticalGradient(
        listOf(Color(0x48FFFFFF), Color(0x24A6C8F8), Color(0x286A8AC0))
    )
    val ActiveChipSky = Brush.verticalGradient(
        listOf(Color(0xFFB3EAFF), Color(0xFF69CAFF), Color(0xFF47B3FF))
    )
    val ResyncGreenFill = Brush.verticalGradient(
        listOf(Color(0x6B6AFFB0), Color(0x5422B862), Color(0x5C15924C))
    )
    val ThemeGradient = Brush.linearGradient(
        listOf(AccentCyan, AccentBlue, AccentViolet)
    )
}

/**
 * Applies smooth, seam-free iOS Liquid Glass real-time backdrop blur (Haze RenderEffect on API 31+,
 * dynamic frost tint fallback on API 24–30) driven live by [LocalGlassBlur].
 */
@Composable
fun Modifier.liquidGlassBlur(
    hazeState: HazeState? = LocalHazeState.current,
    blurDp: Float = LocalGlassBlur.current,
    tintColor: Color = Color(0xFF10192E),
    baseTintAlpha: Float = 0.28f,
    noiseFactor: Float = 0.03f,
): Modifier {
    val clamped = blurDp.coerceIn(0f, 40f)
    val frostRatio = clamped / 40f
    // Slightly deepen the frosted tint as blur increases so text stays super legible over bright artwork.
    val dynamicAlpha = (baseTintAlpha + frostRatio * 0.24f).coerceIn(0.08f, 0.72f)
    val fallbackAlpha = (baseTintAlpha + 0.16f + frostRatio * 0.34f).coerceIn(0.18f, 0.86f)
    return if (hazeState != null && clamped > 0.5f) {
        this.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = tintColor,
                tint = HazeTint(tintColor.copy(alpha = dynamicAlpha)),
                blurRadius = clamped.dp,
                noiseFactor = noiseFactor,
                fallbackTint = HazeTint(tintColor.copy(alpha = fallbackAlpha)),
            ),
        )
    } else if (clamped > 0.5f) {
        this.background(tintColor.copy(alpha = dynamicAlpha * 0.75f))
    } else {
        this.background(tintColor.copy(alpha = 0.06f))
    }
}

/**
 * Smooth feathered iOS Liquid Glass specular sheen + soft inner top highlight.
 * Eliminates the harsh vertical radial-circle cutoff seen on wide list rows.
 */
fun Modifier.liquidGlassGlint(
    topLeftAlpha: Float = 0.44f,
    bottomRightAlpha: Float = 0.20f,
    glintOffsetX: Float = 0.26f,
): Modifier = drawWithContent {
    drawContent()
    val w = size.width
    val h = size.height
    if (w > 0f && h > 0f) {
        val topSheen = (topLeftAlpha * 0.26f).coerceIn(0f, 0.22f)
        val bottomSheen = (bottomRightAlpha * 0.24f).coerceIn(0f, 0.12f)
        // Broad feathered diagonal sheen spanning the entire glass surface (zero hard seam!)
        drawRect(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = topSheen),
                    0.28f to Color.White.copy(alpha = topSheen * 0.32f),
                    0.62f to Color.Transparent,
                    1.0f to Color.White.copy(alpha = bottomSheen),
                ),
                start = Offset(w * (glintOffsetX * 0.35f), 0f),
                end = Offset(w, h),
            )
        )
        // Delicate refracted inner top highlight line
        val lineH = (1.6.dp.toPx()).coerceAtMost(h * 0.15f)
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = (topLeftAlpha * 0.40f).coerceAtMost(0.30f)),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = lineH * 4f,
            ),
            topLeft = Offset(0f, 0f),
            size = Size(w, lineH * 4f),
        )
    }
}

/**
 * Rich iOS 26 deep midnight-blue ambient backdrop with dual sibling Haze sources:
 * - Inner `bgHazeState` captures the glowing backdrop so cards/buttons inside [content] get true frost blur.
 * - Optional [floatingOverlay] receives a combined `dockHazeState` covering BOTH the backdrop (z=0)
 *   AND scrolling screen content (z=1), so the floating dock & mini-player blur real scrolled rows/artwork.
 */
@Composable
fun AmbientGlassBackground(
    modifier: Modifier = Modifier,
    topGlowColor: Color = Color(0xFF0E3E8F),
    secondaryGlowColor: Color = Color(0xFF282B78),
    accentGlowColor: Color = Color(0xFF0E55A0),
    intensity: Float = 1f,
    floatingOverlay: (@Composable BoxScope.(dockHazeState: HazeState) -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val bgHazeState = remember { HazeState() }
    val dockHazeState = remember { HazeState() }

    Box(modifier = modifier.fillMaxSize()) {
        // Layer 0: Luminous ambient backdrop (source for both cards and floating dock)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = bgHazeState, zIndex = 0f)
                .then(if (floatingOverlay != null) Modifier.hazeSource(state = dockHazeState, zIndex = 0f) else Modifier)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF0C224A),
                            Color(0xFF08142E),
                            Color(0xFF070C20),
                            Color(0xFF0A0D22),
                        )
                    )
                ),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            topGlowColor.copy(alpha = (0.60f * intensity).coerceAtMost(0.84f)),
                            topGlowColor.copy(alpha = 0.20f * intensity),
                            Color.Transparent,
                        ),
                        center = Offset(w * 0.5f, h * 0.42f),
                        radius = w * 0.96f,
                    ),
                    radius = w * 0.96f,
                    center = Offset(w * 0.5f, h * 0.42f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            secondaryGlowColor.copy(alpha = (0.52f * intensity).coerceAtMost(0.75f)),
                            secondaryGlowColor.copy(alpha = 0.14f * intensity),
                            Color.Transparent,
                        ),
                        center = Offset(w * 0.78f, h * 0.72f),
                        radius = w * 0.82f,
                    ),
                    radius = w * 0.82f,
                    center = Offset(w * 0.78f, h * 0.72f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentGlowColor.copy(alpha = (0.40f * intensity).coerceAtMost(0.60f)),
                            Color.Transparent,
                        ),
                        center = Offset(w * 0.2f, h * 0.12f),
                        radius = w * 0.72f,
                    ),
                    radius = w * 0.72f,
                    center = Offset(w * 0.2f, h * 0.12f),
                )
            }
        }

        // Layer 1: Main screen content (cards blur Layer 0 via bgHazeState; also recorded into dockHazeState)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (floatingOverlay != null) Modifier.hazeSource(state = dockHazeState, zIndex = 1f) else Modifier),
        ) {
            CompositionLocalProvider(LocalHazeState provides bgHazeState) {
                content()
            }
        }

        // Layer 2: Floating dock / mini-player overlay (blurs BOTH Layer 0 and Layer 1!)
        if (floatingOverlay != null) {
            CompositionLocalProvider(LocalHazeState provides dockHazeState) {
                floatingOverlay(dockHazeState)
            }
        }
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    onClick: (() -> Unit)? = null,
    fill: Brush = GlassPalette.CardFill,
    showGlint: Boolean = true,
    tintColor: Color = Color(0xFF101B36),
    tintAlpha: Float = 0.22f,
    hazeState: HazeState? = LocalHazeState.current,
    content: @Composable BoxScope.() -> Unit,
) {
    val clickableMod = if (onClick != null) Modifier.clickable { onClick() } else Modifier
    Box(
        modifier = modifier
            .clip(shape)
            .liquidGlassBlur(
                hazeState = hazeState,
                tintColor = tintColor,
                baseTintAlpha = tintAlpha,
            )
            .background(fill)
            .then(if (showGlint) Modifier.liquidGlassGlint(topLeftAlpha = 0.34f, bottomRightAlpha = 0.14f) else Modifier)
            .border(width = 0.9.dp, brush = GlassPalette.CardRim, shape = shape)
            .then(clickableMod),
        content = content,
    )
}

@Composable
fun GlassCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    tint: Color = Color.White,
    hazeState: HazeState? = LocalHazeState.current,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .liquidGlassBlur(
                hazeState = hazeState,
                tintColor = Color(0xFF14203C),
                baseTintAlpha = 0.26f,
            )
            .background(GlassPalette.StrongGlassFill)
            .liquidGlassGlint(topLeftAlpha = 0.48f, bottomRightAlpha = 0.20f, glintOffsetX = 0.3f)
            .border(1.dp, GlassPalette.CardRim, CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun GlassPillButton(
    modifier: Modifier = Modifier,
    active: Boolean = false,
    fillOverride: Brush? = null,
    rimOverride: Brush? = null,
    hazeState: HazeState? = LocalHazeState.current,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val bg = fillOverride ?: if (active) GlassPalette.WhitePillFill else GlassPalette.CardFill
    val rim = rimOverride ?: if (active) {
        Brush.linearGradient(listOf(Color.White, Color(0xFFD6EAFF), Color.White))
    } else {
        GlassPalette.SoftRim
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .then(
                if (!active && fillOverride == null) {
                    Modifier.liquidGlassBlur(
                        hazeState = hazeState,
                        tintColor = Color(0xFF13203C),
                        baseTintAlpha = 0.24f,
                    )
                } else Modifier
            )
            .background(bg)
            .liquidGlassGlint(topLeftAlpha = if (active) 0.42f else 0.32f, bottomRightAlpha = 0.12f)
            .border(width = 0.9.dp, brush = rim, shape = RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        content = content,
    )
}

/**
 * Exact thick glossy green-glowing capsule slider matching Screenshots 1, 2, 3.
 */
@Composable
fun LiquidGlassSlider(
    valueFraction: Float,
    onValueFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    activeColorStart: Color = Color(0xFF70FFB2),
    activeColorEnd: Color = Color(0xFF39E880),
    showEndDot: Boolean = true,
) {
    val frac = valueFraction.coerceIn(0f, 1f)
    Box(
        modifier = modifier.height(30.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Luminous glowing capsule track + tall vertical pill thumb
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
        ) {
            val w = size.width
            val h = size.height
            val trackH = 9.dp.toPx()
            val trackTop = (h - trackH) / 2f
            val corner = CornerRadius(trackH / 2f, trackH / 2f)

            // Unfilled frosted glass track
            drawRoundRect(
                color = Color(0x40FFFFFF),
                topLeft = Offset(0f, trackTop),
                size = Size(w, trackH),
                cornerRadius = corner,
            )
            // Tiny end dot like Screenshot 2
            if (showEndDot && frac < 0.94f) {
                drawCircle(
                    color = activeColorEnd.copy(alpha = 0.85f),
                    radius = 2.6.dp.toPx(),
                    center = Offset(w - 10.dp.toPx(), h / 2f),
                )
            }

            val fillW = (w * frac).coerceAtLeast(trackH)
            // Soft outer emerald glow
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    listOf(activeColorStart.copy(alpha = 0.35f), activeColorEnd.copy(alpha = 0.45f)),
                    startX = 0f,
                    endX = fillW,
                ),
                topLeft = Offset(-2.dp.toPx(), trackTop - 3.dp.toPx()),
                size = Size(fillW + 4.dp.toPx(), trackH + 6.dp.toPx()),
                cornerRadius = CornerRadius((trackH + 6.dp.toPx()) / 2f),
            )
            // Active glowing gradient fill
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    listOf(activeColorStart, activeColorEnd),
                    startX = 0f,
                    endX = fillW,
                ),
                topLeft = Offset(0f, trackTop),
                size = Size(fillW, trackH),
                cornerRadius = corner,
            )

            // Tall glowing vertical capsule thumb (exact Screenshots 1–3 style!)
            val thumbW = 5.5.dp.toPx()
            val thumbH = 22.dp.toPx()
            val thumbX = (w * frac - thumbW / 2f).coerceIn(0f, w - thumbW)
            val thumbTop = (h - thumbH) / 2f
            drawRoundRect(
                color = Color(0x558AFFBE),
                topLeft = Offset(thumbX - 2.5.dp.toPx(), thumbTop - 2.dp.toPx()),
                size = Size(thumbW + 5.dp.toPx(), thumbH + 4.dp.toPx()),
                cornerRadius = CornerRadius(thumbW, thumbW),
            )
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color(0xFFD9FFEA), activeColorStart, activeColorEnd)),
                topLeft = Offset(thumbX, thumbTop),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f),
            )
        }

        // Invisible interactive Material Slider overlaid for buttery smooth drag/seek
        androidx.compose.material3.Slider(
            value = frac,
            onValueChange = onValueFractionChange,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = Color.Transparent,
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Floating mini track glass bar sitting above the bottom dock with real-time backdrop blur.
 */
@Composable
fun MiniTrackGlassBar(
    track: TrackItem,
    isLiveSynced: Boolean,
    isPlaying: Boolean,
    onOpen: () -> Unit,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = LocalHazeState.current,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(24.dp), ambientColor = Color(0x80000000), spotColor = Color(0x80000000))
            .clip(RoundedCornerShape(24.dp))
            .liquidGlassBlur(
                hazeState = hazeState,
                tintColor = Color(0xFF10192F),
                baseTintAlpha = 0.34f,
                noiseFactor = 0.035f,
            )
            .background(
                Brush.verticalGradient(listOf(Color(0x28FFFFFF), Color(0x169DB4DA), Color(0x28202B48)))
            )
            .liquidGlassGlint(topLeftAlpha = 0.34f, bottomRightAlpha = 0.14f, glintOffsetX = 0.25f)
            .border(1.dp, GlassPalette.CardRim, RoundedCornerShape(24.dp))
            .clickable { onOpen() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = track.highResArtworkUrl,
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(0.7.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.1f)),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isLiveSynced) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(GlassPalette.LiveGreen)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = track.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = track.artist,
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(GlassPalette.StrongGlassFill)
                .border(1.dp, GlassPalette.CardRim, CircleShape)
                .clickable { if (track.previewUrl.isNotBlank()) onTogglePlay() else onOpen() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = "Play/Pause",
                tint = Color.White,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

/**
 * Floating iOS 26 Liquid Glass dock with real-time Haze backdrop blur,
 * thick convex active pill bubble, and separate floating circular Search glass button.
 */
@Composable
fun GlassFloatingDock(
    currentScreen: AppScreen,
    onNavigate: (AppScreen) -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = LocalHazeState.current,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(66.dp)
                .shadow(20.dp, RoundedCornerShape(50), ambientColor = Color(0x90000000), spotColor = Color(0x90000000))
                .clip(RoundedCornerShape(50))
                .liquidGlassBlur(
                    hazeState = hazeState,
                    tintColor = Color(0xFF0E172E),
                    baseTintAlpha = 0.36f,
                    noiseFactor = 0.04f,
                )
                .background(GlassPalette.DockFill)
                .liquidGlassGlint(topLeftAlpha = 0.30f, bottomRightAlpha = 0.14f, glintOffsetX = 0.22f)
                .border(1.dp, GlassPalette.CardRim, RoundedCornerShape(50))
                .padding(5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DockTabItem(
                icon = Icons.Rounded.GraphicEq,
                label = "Listen",
                selected = currentScreen == AppScreen.HOME,
                onClick = { onNavigate(AppScreen.HOME) },
                modifier = Modifier.weight(1f),
            )
            DockTabItem(
                icon = Icons.Rounded.LibraryMusic,
                label = "Library",
                selected = currentScreen == AppScreen.LIBRARY,
                onClick = { onNavigate(AppScreen.LIBRARY) },
                modifier = Modifier.weight(1f),
            )
            DockTabItem(
                icon = Icons.Rounded.Leaderboard,
                label = "Charts",
                selected = currentScreen == AppScreen.CHARTS,
                onClick = { onNavigate(AppScreen.CHARTS) },
                modifier = Modifier.weight(1f),
            )
        }

        // Separate circular Search glass bubble with real-time backdrop blur
        Box(
            modifier = Modifier
                .size(66.dp)
                .shadow(20.dp, CircleShape, ambientColor = Color(0x90000000), spotColor = Color(0x90000000))
                .clip(CircleShape)
                .then(
                    if (currentScreen == AppScreen.SEARCH) {
                        Modifier.background(GlassPalette.ThemeGradient)
                    } else {
                        Modifier
                            .liquidGlassBlur(
                                hazeState = hazeState,
                                tintColor = Color(0xFF0E172E),
                                baseTintAlpha = 0.36f,
                                noiseFactor = 0.04f,
                            )
                            .background(GlassPalette.DockFill)
                    }
                )
                .liquidGlassGlint(topLeftAlpha = 0.42f, bottomRightAlpha = 0.18f, glintOffsetX = 0.3f)
                .border(1.dp, GlassPalette.CardRim, CircleShape)
                .clickable { onOpenSearch() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search",
                tint = Color.White,
                modifier = Modifier.size(27.dp),
            )
        }
    }
}

@Composable
private fun DockTabItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(50))
            .then(
                if (selected) {
                    Modifier
                        .background(GlassPalette.DockActivePill)
                        .liquidGlassGlint(topLeftAlpha = 0.44f, bottomRightAlpha = 0.18f, glintOffsetX = 0.35f)
                        .border(0.9.dp, GlassPalette.CardRim, RoundedCornerShape(50))
                } else Modifier
            )
            .clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) GlassPalette.AccentCyan else Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.8f),
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}
