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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
        listOf(Color(0x38FFFFFF), Color(0x20FFFFFF), Color(0x16FFFFFF))
    )
    val CardFillDark = Brush.verticalGradient(
        listOf(Color(0x2AFFFFFF), Color(0x14FFFFFF), Color(0x0EFFFFFF))
    )
    val CardRim = Brush.linearGradient(
        listOf(
            Color(0x9EFFFFFF),
            Color(0x36FFFFFF),
            Color(0x22FFFFFF),
            Color(0x70FFFFFF),
        )
    )
    val SoftRim = Brush.linearGradient(
        listOf(
            Color(0x80FFFFFF),
            Color(0x26FFFFFF),
            Color(0x18FFFFFF),
            Color(0x52FFFFFF),
        )
    )
    val StrongGlassFill = Brush.verticalGradient(
        listOf(Color(0x4AFFFFFF), Color(0x26FFFFFF), Color(0x1CFFFFFF))
    )
    val WhitePillFill = Brush.verticalGradient(
        listOf(Color(0xFFFFFFFF), Color(0xFFE7EFF7), Color(0xFFDCE6F2))
    )
    val DockFill = Brush.verticalGradient(
        listOf(Color(0x5E283254), Color(0x70161D35), Color(0x7A10162B))
    )
    val DockActivePill = Brush.verticalGradient(
        listOf(Color(0x66FFFFFF), Color(0x30A6C8F8), Color(0x367294C8))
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
 * Adds the signature iOS 26 Liquid Glass top-left / bottom-right specular lens glint flares.
 */
fun Modifier.liquidGlassGlint(
    topLeftAlpha: Float = 0.52f,
    bottomRightAlpha: Float = 0.24f,
    glintOffsetX: Float = 0.26f,
): Modifier = drawWithContent {
    drawContent()
    val w = size.width
    val h = size.height
    if (w > 0f && h > 0f) {
        // Top specular glint
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = topLeftAlpha), Color.Transparent),
                center = Offset(w * glintOffsetX, 0f),
                radius = minOf(w, h) * 0.58f,
            ),
            radius = minOf(w, h) * 0.58f,
            center = Offset(w * glintOffsetX, 0f),
        )
        // Bottom subtle bounce glint
        if (bottomRightAlpha > 0f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = bottomRightAlpha), Color.Transparent),
                    center = Offset(w * (1f - glintOffsetX * 0.8f), h),
                    radius = minOf(w, h) * 0.45f,
                ),
                radius = minOf(w, h) * 0.45f,
                center = Offset(w * (1f - glintOffsetX * 0.8f), h),
            )
        }
    }
}

/**
 * Rich iOS 26 deep midnight-blue ambient backdrop matching Screenshot 4.
 */
@Composable
fun AmbientGlassBackground(
    modifier: Modifier = Modifier,
    topGlowColor: Color = Color(0xFF0E3E8F),
    secondaryGlowColor: Color = Color(0xFF282B78),
    accentGlowColor: Color = Color(0xFF0E55A0),
    intensity: Float = 1f,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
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
                        topGlowColor.copy(alpha = (0.56f * intensity).coerceAtMost(0.8f)),
                        topGlowColor.copy(alpha = 0.16f * intensity),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.5f, h * 0.42f),
                    radius = w * 0.92f,
                ),
                radius = w * 0.92f,
                center = Offset(w * 0.5f, h * 0.42f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondaryGlowColor.copy(alpha = (0.48f * intensity).coerceAtMost(0.72f)),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.78f, h * 0.72f),
                    radius = w * 0.78f,
                ),
                radius = w * 0.78f,
                center = Offset(w * 0.78f, h * 0.72f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentGlowColor.copy(alpha = (0.34f * intensity).coerceAtMost(0.55f)),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.2f, h * 0.12f),
                    radius = w * 0.7f,
                ),
                radius = w * 0.7f,
                center = Offset(w * 0.2f, h * 0.12f),
            )
        }
        content()
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    onClick: (() -> Unit)? = null,
    fill: Brush = GlassPalette.CardFill,
    showGlint: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val clickableMod = if (onClick != null) Modifier.clickable { onClick() } else Modifier
    Box(
        modifier = modifier
            .clip(shape)
            .background(fill)
            .then(if (showGlint) Modifier.liquidGlassGlint(topLeftAlpha = 0.44f, bottomRightAlpha = 0.2f) else Modifier)
            .border(width = 1.dp, brush = GlassPalette.CardRim, shape = shape)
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
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(GlassPalette.StrongGlassFill)
            .liquidGlassGlint(topLeftAlpha = 0.55f, bottomRightAlpha = 0.24f, glintOffsetX = 0.3f)
            .border(1.1.dp, GlassPalette.CardRim, CircleShape)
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
            .background(bg)
            .liquidGlassGlint(topLeftAlpha = if (active) 0.6f else 0.4f, bottomRightAlpha = 0.14f)
            .border(width = 1.dp, brush = rim, shape = RoundedCornerShape(50))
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
 * Exact Screenshot 4 floating mini track glass bar sitting above the bottom dock.
 */
@Composable
fun MiniTrackGlassBar(
    track: TrackItem,
    isLiveSynced: Boolean,
    isPlaying: Boolean,
    onOpen: () -> Unit,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(24.dp), ambientColor = Color(0x80000000), spotColor = Color(0x80000000))
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(listOf(Color(0x45FFFFFF), Color(0x229DB4DA), Color(0x362C3758)))
            )
            .liquidGlassGlint(topLeftAlpha = 0.38f, bottomRightAlpha = 0.16f, glintOffsetX = 0.25f)
            .border(1.1.dp, GlassPalette.CardRim, RoundedCornerShape(24.dp))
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
 * Exact Screenshot 4 floating iOS 26 Liquid Glass dock with thick convex active pill bubble
 * and separate floating circular Search glass button.
 */
@Composable
fun GlassFloatingDock(
    currentScreen: AppScreen,
    onNavigate: (AppScreen) -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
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
                .shadow(18.dp, RoundedCornerShape(50), ambientColor = Color(0x90000000), spotColor = Color(0x90000000))
                .clip(RoundedCornerShape(50))
                .background(
                    Brush.verticalGradient(listOf(Color(0x44FFFFFF), Color(0x229DB4DA), Color(0x38283352)))
                )
                .liquidGlassGlint(topLeftAlpha = 0.34f, bottomRightAlpha = 0.14f, glintOffsetX = 0.22f)
                .border(1.2.dp, GlassPalette.CardRim, RoundedCornerShape(50))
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

        // Separate circular Search glass bubble (exact Screenshot 4!)
        Box(
            modifier = Modifier
                .size(66.dp)
                .shadow(18.dp, CircleShape, ambientColor = Color(0x90000000), spotColor = Color(0x90000000))
                .clip(CircleShape)
                .background(
                    if (currentScreen == AppScreen.SEARCH) {
                        GlassPalette.ThemeGradient
                    } else {
                        Brush.verticalGradient(listOf(Color(0x46FFFFFF), Color(0x249DB4DA), Color(0x38283352)))
                    }
                )
                .liquidGlassGlint(topLeftAlpha = 0.45f, bottomRightAlpha = 0.2f, glintOffsetX = 0.3f)
                .border(1.2.dp, GlassPalette.CardRim, CircleShape)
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
                        .liquidGlassGlint(topLeftAlpha = 0.56f, bottomRightAlpha = 0.22f, glintOffsetX = 0.35f)
                        .border(1.dp, GlassPalette.CardRim, RoundedCornerShape(50))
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
