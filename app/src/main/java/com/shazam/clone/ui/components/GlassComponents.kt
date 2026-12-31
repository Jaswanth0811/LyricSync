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
import androidx.compose.material.icons.rounded.People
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
import com.shazam.clone.ui.theme.LocalMonoPalette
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

/**
 * Full Black & White monochrome GlassPalette constants.
 */
object GlassPalette {
    val AccentCyan = Color(0xFFFFFFFF)
    val AccentSky = Color(0xFFE4E4E7)
    val AccentBlue = Color(0xFFD4D4D8)
    val AccentViolet = Color(0xFFA1A1AA)
    val LiveGreen = Color(0xFFFFFFFF)
    val LiveGreenDeep = Color(0xFF27272A)
    val BookmarkCyan = Color(0xFFFFFFFF)
    val Obsidian = Color(0xFF000000)

    val CardFill = Brush.verticalGradient(
        listOf(Color(0x22FFFFFF), Color(0x12FFFFFF), Color(0x0CFFFFFF))
    )
    val CardFillDark = Brush.verticalGradient(
        listOf(Color(0x1EFFFFFF), Color(0x0EFFFFFF), Color(0x0AFFFFFF))
    )
    val CardRim = Brush.linearGradient(
        listOf(
            Color(0x64FFFFFF),
            Color(0x20FFFFFF),
            Color(0x12FFFFFF),
            Color(0x42FFFFFF),
        )
    )
    val SoftRim = Brush.linearGradient(
        listOf(
            Color(0x52FFFFFF),
            Color(0x18FFFFFF),
            Color(0x0EFFFFFF),
            Color(0x34FFFFFF),
        )
    )
    val StrongGlassFill = Brush.verticalGradient(
        listOf(Color(0x2FFFFFFF), Color(0x1AFFFFFF), Color(0x12FFFFFF))
    )
    val WhitePillFill = Brush.verticalGradient(
        listOf(Color(0xFFFFFFFF), Color(0xFFF4F4F5), Color(0xFFE4E4E7))
    )
    val DockFill = Brush.verticalGradient(
        listOf(Color(0x3A1E1E21), Color(0x4E111113), Color(0x62060607))
    )
    val DockActivePill = Brush.verticalGradient(
        listOf(Color(0x42FFFFFF), Color(0x24FFFFFF), Color(0x20D4D4D8))
    )
    val ActiveChipSky = Brush.verticalGradient(
        listOf(Color(0xFFFFFFFF), Color(0xFFE4E4E7), Color(0xFFD4D4D8))
    )
    val ResyncGreenFill = Brush.verticalGradient(
        listOf(Color(0xFF3F3F46), Color(0xFF18181B), Color(0xFF09090B))
    )
    val ThemeGradient = Brush.linearGradient(
        listOf(Color(0xFF3F3F46), Color(0xFF18181B), Color(0xFF000000))
    )
}

/**
 * Applies smooth, seam-free iOS Liquid Glass real-time backdrop blur (Haze RenderEffect on API 31+,
 * dynamic monochrome frost tint fallback on API 24–30) driven live by [LocalGlassBlur] and [LocalMonoPalette].
 */
@Composable
fun Modifier.liquidGlassBlur(
    hazeState: HazeState? = LocalHazeState.current,
    blurDp: Float = LocalGlassBlur.current,
    tintColor: Color = LocalMonoPalette.current.glassTint,
    baseTintAlpha: Float = LocalMonoPalette.current.glassBaseAlpha,
    noiseFactor: Float = 0.03f,
): Modifier {
    val clamped = blurDp.coerceIn(0f, 40f)
    val frostRatio = clamped / 40f
    val dynamicAlpha = (baseTintAlpha + frostRatio * 0.24f).coerceIn(0.08f, 0.78f)
    val fallbackAlpha = (baseTintAlpha + 0.16f + frostRatio * 0.34f).coerceIn(0.20f, 0.90f)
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
        this.background(tintColor.copy(alpha = dynamicAlpha * 0.8f))
    } else {
        this.background(tintColor.copy(alpha = 0.08f))
    }
}

/**
 * Smooth feathered iOS Liquid Glass specular sheen + soft inner top highlight (zero vertical seam).
 */
fun Modifier.liquidGlassGlint(
    topLeftAlpha: Float = 0.40f,
    bottomRightAlpha: Float = 0.18f,
    glintOffsetX: Float = 0.26f,
): Modifier = drawWithContent {
    drawContent()
    val w = size.width
    val h = size.height
    if (w > 0f && h > 0f) {
        val topSheen = (topLeftAlpha * 0.22f).coerceIn(0f, 0.20f)
        val bottomSheen = (bottomRightAlpha * 0.20f).coerceIn(0f, 0.10f)
        drawRect(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = topSheen),
                    0.28f to Color.White.copy(alpha = topSheen * 0.30f),
                    0.62f to Color.Transparent,
                    1.0f to Color.White.copy(alpha = bottomSheen),
                ),
                start = Offset(w * (glintOffsetX * 0.35f), 0f),
                end = Offset(w, h),
            )
        )
        val lineH = (1.5.dp.toPx()).coerceAtMost(h * 0.15f)
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = (topLeftAlpha * 0.34f).coerceAtMost(0.26f)),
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
 * Monochrome Black & White ambient backdrop supporting Dark (OLED black) and Light (crisp white)
 * modes with dual sibling Haze sources for live backdrop blur behind cards and floating docks.
 */
@Composable
fun AmbientGlassBackground(
    modifier: Modifier = Modifier,
    topGlowColor: Color = LocalMonoPalette.current.glowTop,
    secondaryGlowColor: Color = LocalMonoPalette.current.glowSecondary,
    accentGlowColor: Color = LocalMonoPalette.current.glowAccent,
    intensity: Float = 1f,
    floatingOverlay: (@Composable BoxScope.(dockHazeState: HazeState) -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val mono = LocalMonoPalette.current
    val bgHazeState = remember { HazeState() }
    val dockHazeState = remember { HazeState() }

    Box(modifier = modifier.fillMaxSize()) {
        // Layer 0: Pure monochrome ambient backdrop
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = bgHazeState, zIndex = 0f)
                .then(if (floatingOverlay != null) Modifier.hazeSource(state = dockHazeState, zIndex = 0f) else Modifier)
                .background(Brush.verticalGradient(mono.bgGradient)),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val baseGlow = if (mono.isDark) 0.38f else 0.55f

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            mono.glowTop.copy(alpha = (baseGlow * intensity).coerceAtMost(0.75f)),
                            mono.glowTop.copy(alpha = 0.12f * intensity),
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
                            mono.glowSecondary.copy(alpha = (baseGlow * 0.85f * intensity).coerceAtMost(0.65f)),
                            Color.Transparent,
                        ),
                        center = Offset(w * 0.8f, h * 0.72f),
                        radius = w * 0.82f,
                    ),
                    radius = w * 0.82f,
                    center = Offset(w * 0.8f, h * 0.72f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            mono.glowAccent.copy(alpha = (baseGlow * 0.65f * intensity).coerceAtMost(0.55f)),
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

        // Layer 1: Main screen content
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (floatingOverlay != null) Modifier.hazeSource(state = dockHazeState, zIndex = 1f) else Modifier),
        ) {
            CompositionLocalProvider(LocalHazeState provides bgHazeState) {
                content()
            }
        }

        // Layer 2: Floating dock / mini-player overlay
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
    fill: Brush? = null,
    showGlint: Boolean = true,
    tintColor: Color? = null,
    tintAlpha: Float? = null,
    hazeState: HazeState? = LocalHazeState.current,
    content: @Composable BoxScope.() -> Unit,
) {
    val mono = LocalMonoPalette.current
    val resolvedFill = fill ?: mono.cardFillBrush
    val resolvedTint = tintColor ?: mono.glassTint
    val resolvedAlpha = tintAlpha ?: mono.glassBaseAlpha
    val clickableMod = if (onClick != null) Modifier.clickable { onClick() } else Modifier
    Box(
        modifier = modifier
            .clip(shape)
            .liquidGlassBlur(
                hazeState = hazeState,
                tintColor = resolvedTint,
                baseTintAlpha = resolvedAlpha,
            )
            .background(resolvedFill)
            .then(if (showGlint) Modifier.liquidGlassGlint(topLeftAlpha = 0.28f, bottomRightAlpha = 0.12f) else Modifier)
            .border(width = 0.9.dp, brush = mono.cardRimBrush, shape = shape)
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
    tint: Color = LocalMonoPalette.current.fg,
    hazeState: HazeState? = LocalHazeState.current,
) {
    val mono = LocalMonoPalette.current
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .liquidGlassBlur(
                hazeState = hazeState,
                tintColor = mono.glassTint,
                baseTintAlpha = mono.glassBaseAlpha,
            )
            .background(mono.strongGlassFillBrush)
            .liquidGlassGlint(topLeftAlpha = 0.40f, bottomRightAlpha = 0.16f, glintOffsetX = 0.3f)
            .border(0.95.dp, mono.cardRimBrush, CircleShape)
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
    val mono = LocalMonoPalette.current
    val bg = fillOverride ?: if (active) mono.activePillFillBrush else mono.cardFillBrush
    val rim = rimOverride ?: if (active) {
        Brush.linearGradient(listOf(mono.fg.copy(alpha = 0.8f), mono.fg.copy(alpha = 0.3f), mono.fg.copy(alpha = 0.8f)))
    } else {
        mono.softRimBrush
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .then(
                if (!active && fillOverride == null) {
                    Modifier.liquidGlassBlur(
                        hazeState = hazeState,
                        tintColor = mono.glassTint,
                        baseTintAlpha = mono.glassBaseAlpha,
                    )
                } else Modifier
            )
            .background(bg)
            .liquidGlassGlint(topLeftAlpha = if (active) 0.36f else 0.28f, bottomRightAlpha = 0.10f)
            .border(width = 0.9.dp, brush = rim, shape = RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        content = content,
    )
}

/**
 * Sleek monochrome Black & White capsule slider with tall vertical pill thumb.
 */
@Composable
fun LiquidGlassSlider(
    valueFraction: Float,
    onValueFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    activeColorStart: Color = LocalMonoPalette.current.fg,
    activeColorEnd: Color = LocalMonoPalette.current.fg.copy(alpha = 0.85f),
    showEndDot: Boolean = true,
) {
    val mono = LocalMonoPalette.current
    val frac = valueFraction.coerceIn(0f, 1f)
    Box(
        modifier = modifier.height(30.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
        ) {
            val w = size.width
            val h = size.height
            val trackH = 8.dp.toPx()
            val trackTop = (h - trackH) / 2f
            val corner = CornerRadius(trackH / 2f, trackH / 2f)

            drawRoundRect(
                color = mono.fg.copy(alpha = 0.22f),
                topLeft = Offset(0f, trackTop),
                size = Size(w, trackH),
                cornerRadius = corner,
            )
            if (showEndDot && frac < 0.94f) {
                drawCircle(
                    color = mono.fg.copy(alpha = 0.55f),
                    radius = 2.4.dp.toPx(),
                    center = Offset(w - 10.dp.toPx(), h / 2f),
                )
            }

            val fillW = (w * frac).coerceAtLeast(trackH)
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

            val thumbW = 5.5.dp.toPx()
            val thumbH = 21.dp.toPx()
            val thumbX = (w * frac - thumbW / 2f).coerceIn(0f, w - thumbW)
            val thumbTop = (h - thumbH) / 2f
            drawRoundRect(
                color = mono.fg.copy(alpha = 0.22f),
                topLeft = Offset(thumbX - 2.dp.toPx(), thumbTop - 1.5.dp.toPx()),
                size = Size(thumbW + 4.dp.toPx(), thumbH + 3.dp.toPx()),
                cornerRadius = CornerRadius(thumbW, thumbW),
            )
            drawRoundRect(
                color = mono.fg,
                topLeft = Offset(thumbX, thumbTop),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f),
            )
        }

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
 * Floating monochrome mini track glass bar sitting above the bottom dock with real-time backdrop blur.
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
    val mono = LocalMonoPalette.current
    val shadowAlpha = if (mono.isDark) 0x80000000 else 0x26000000
    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(24.dp), ambientColor = Color(shadowAlpha), spotColor = Color(shadowAlpha))
            .clip(RoundedCornerShape(24.dp))
            .liquidGlassBlur(
                hazeState = hazeState,
                tintColor = mono.dockTint,
                baseTintAlpha = if (mono.isDark) 0.40f else 0.56f,
                noiseFactor = 0.035f,
            )
            .background(mono.dockFillBrush)
            .liquidGlassGlint(topLeftAlpha = 0.28f, bottomRightAlpha = 0.12f, glintOffsetX = 0.25f)
            .border(0.95.dp, mono.cardRimBrush, RoundedCornerShape(24.dp))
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
                .border(0.7.dp, mono.fg.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                .background(mono.fg.copy(alpha = 0.08f)),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isLiveSynced) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(mono.fg)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = track.title,
                    color = mono.fg,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = track.artist,
                color = mono.fgSecondary,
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
                .background(mono.strongGlassFillBrush)
                .border(0.9.dp, mono.cardRimBrush, CircleShape)
                .clickable { if (track.previewUrl.isNotBlank()) onTogglePlay() else onOpen() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = "Play/Pause",
                tint = mono.fg,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

/**
 * Floating monochrome iOS 26 Liquid Glass dock with real-time Haze backdrop blur
 * and separate floating circular Search glass button.
 */
@Composable
fun GlassFloatingDock(
    currentScreen: AppScreen,
    onNavigate: (AppScreen) -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = LocalHazeState.current,
) {
    val mono = LocalMonoPalette.current
    val shadowAlpha = if (mono.isDark) 0x90000000 else 0x26000000
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(66.dp)
                .shadow(20.dp, RoundedCornerShape(50), ambientColor = Color(shadowAlpha), spotColor = Color(shadowAlpha))
                .clip(RoundedCornerShape(50))
                .liquidGlassBlur(
                    hazeState = hazeState,
                    tintColor = mono.dockTint,
                    baseTintAlpha = if (mono.isDark) 0.44f else 0.58f,
                    noiseFactor = 0.04f,
                )
                .background(mono.dockFillBrush)
                .liquidGlassGlint(topLeftAlpha = 0.24f, bottomRightAlpha = 0.12f, glintOffsetX = 0.22f)
                .border(0.95.dp, mono.cardRimBrush, RoundedCornerShape(50))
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
            DockTabItem(
                icon = Icons.Rounded.People,
                label = "Artists",
                selected = currentScreen == AppScreen.ARTISTS,
                onClick = { onNavigate(AppScreen.ARTISTS) },
                modifier = Modifier.weight(1f),
            )
        }

        // Separate circular Search glass bubble
        val searchSelected = currentScreen == AppScreen.SEARCH
        Box(
            modifier = Modifier
                .size(66.dp)
                .shadow(20.dp, CircleShape, ambientColor = Color(shadowAlpha), spotColor = Color(shadowAlpha))
                .clip(CircleShape)
                .then(
                    if (searchSelected) {
                        Modifier.background(mono.activePillFillBrush)
                    } else {
                        Modifier
                            .liquidGlassBlur(
                                hazeState = hazeState,
                                tintColor = mono.dockTint,
                                baseTintAlpha = if (mono.isDark) 0.44f else 0.58f,
                                noiseFactor = 0.04f,
                            )
                            .background(mono.dockFillBrush)
                    }
                )
                .liquidGlassGlint(topLeftAlpha = 0.34f, bottomRightAlpha = 0.14f, glintOffsetX = 0.3f)
                .border(0.95.dp, mono.cardRimBrush, CircleShape)
                .clickable { onOpenSearch() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search",
                tint = if (searchSelected) mono.activePillFg else mono.fg,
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
    val mono = LocalMonoPalette.current
    Column(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(50))
            .then(
                if (selected) {
                    Modifier
                        .background(mono.activePillFillBrush)
                        .liquidGlassGlint(topLeftAlpha = 0.36f, bottomRightAlpha = 0.12f, glintOffsetX = 0.35f)
                        .border(0.85.dp, mono.cardRimBrush, RoundedCornerShape(50))
                } else Modifier
            )
            .clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) mono.activePillFg else mono.fgSecondary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = if (selected) mono.activePillFg else mono.fgSecondary,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
    }
}
