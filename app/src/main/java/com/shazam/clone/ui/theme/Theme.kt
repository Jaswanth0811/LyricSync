package com.shazam.clone.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.shazam.clone.model.AppThemeMode

/**
 * Legacy monochrome palette constants (pure Black & White).
 */
object ShazamColors {
    val PrimaryBlue = Color(0xFFFFFFFF)
    val ElectricCyan = Color(0xFFE4E4E7)
    val DeepBlue = Color(0xFF18181B)
    val MidnightBlue = Color(0xFF000000)
    val TrueBlack = Color(0xFF000000)
    val SurfaceDark = Color(0xFF0A0A0A)
    val CardDark = Color(0xFF141414)
    val CardElevated = Color(0xFF1F1F1F)
    val GlassWhite = Color(0x1EFFFFFF)
    val GlassWhiteStrong = Color(0x33FFFFFF)
    val GlassBorder = Color(0x28FFFFFF)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xB3FFFFFF)
    val TextTertiary = Color(0x6EFFFFFF)
    val SuccessGreen = Color(0xFFFFFFFF)
    val DangerRed = Color(0xFFD4D4D8)
    val GoldAccent = Color(0xFFFFFFFF)
}

/**
 * Dynamic full Black & White monochrome palette supporting System, Light, and Dark modes.
 */
@Immutable
data class MonoPalette(
    val isDark: Boolean,
    val bg: Color,
    val bgGradient: List<Color>,
    val glowTop: Color,
    val glowSecondary: Color,
    val glowAccent: Color,
    val fg: Color,
    val fgSecondary: Color,
    val fgMuted: Color,
    val fgInverted: Color,
    val accentBg: Color,
    val accentFg: Color,
    val divider: Color,
    val glassTint: Color,
    val glassBaseAlpha: Float,
    val cardFill: List<Color>,
    val cardRim: List<Color>,
    val softRim: List<Color>,
    val strongGlassFill: List<Color>,
    val dockTint: Color,
    val dockFill: List<Color>,
    val dockActivePill: List<Color>,
    val activePillFill: List<Color>,
    val activePillFg: Color,
    val fieldBg: Color,
    val fieldFocusedBg: Color,
    val fieldBorder: Color,
    val fieldFocusedBorder: Color,
    val dialogFill: List<Color>,
    val danger: Color,
) {
    val cardFillBrush: Brush get() = Brush.verticalGradient(cardFill)
    val cardRimBrush: Brush get() = Brush.linearGradient(cardRim)
    val softRimBrush: Brush get() = Brush.linearGradient(softRim)
    val strongGlassFillBrush: Brush get() = Brush.verticalGradient(strongGlassFill)
    val dockFillBrush: Brush get() = Brush.verticalGradient(dockFill)
    val dockActivePillBrush: Brush get() = Brush.verticalGradient(dockActivePill)
    val activePillFillBrush: Brush get() = Brush.verticalGradient(activePillFill)
    val dialogFillBrush: Brush get() = Brush.verticalGradient(dialogFill)
}

val DarkMonoPalette = MonoPalette(
    isDark = true,
    bg = Color(0xFF000000),
    bgGradient = listOf(Color(0xFF121214), Color(0xFF070708), Color(0xFF000000), Color(0xFF050506)),
    glowTop = Color(0xFF343438),
    glowSecondary = Color(0xFF222226),
    glowAccent = Color(0xFF2B2B30),
    fg = Color(0xFFFFFFFF),
    fgSecondary = Color(0xB8FFFFFF),
    fgMuted = Color(0x78FFFFFF),
    fgInverted = Color(0xFF000000),
    accentBg = Color(0xFFFFFFFF),
    accentFg = Color(0xFF000000),
    divider = Color(0x1CFFFFFF),
    glassTint = Color(0xFF0E0E10),
    glassBaseAlpha = 0.30f,
    cardFill = listOf(Color(0x22FFFFFF), Color(0x12FFFFFF), Color(0x0CFFFFFF)),
    cardRim = listOf(Color(0x64FFFFFF), Color(0x20FFFFFF), Color(0x12FFFFFF), Color(0x42FFFFFF)),
    softRim = listOf(Color(0x52FFFFFF), Color(0x18FFFFFF), Color(0x0EFFFFFF), Color(0x34FFFFFF)),
    strongGlassFill = listOf(Color(0x2FFFFFFF), Color(0x1AFFFFFF), Color(0x12FFFFFF)),
    dockTint = Color(0xFF09090B),
    dockFill = listOf(Color(0x3A1E1E21), Color(0x4E111113), Color(0x62060607)),
    dockActivePill = listOf(Color(0x42FFFFFF), Color(0x24FFFFFF), Color(0x20D4D4D8)),
    activePillFill = listOf(Color(0xFFFFFFFF), Color(0xFFF4F4F5), Color(0xFFE4E4E7)),
    activePillFg = Color(0xFF000000),
    fieldBg = Color(0x16FFFFFF),
    fieldFocusedBg = Color(0x22FFFFFF),
    fieldBorder = Color(0x26FFFFFF),
    fieldFocusedBorder = Color(0xD9FFFFFF),
    dialogFill = listOf(Color(0xF51A1A1D), Color(0xF80A0A0C)),
    danger = Color(0xFFE4E4E7),
)

val LightMonoPalette = MonoPalette(
    isDark = false,
    bg = Color(0xFFFFFFFF),
    bgGradient = listOf(Color(0xFFFFFFFF), Color(0xFFF7F7F8), Color(0xFFF0F0F3), Color(0xFFEAEAEF)),
    glowTop = Color(0xFFD4D4D8),
    glowSecondary = Color(0xFFE4E4E7),
    glowAccent = Color(0xFFDADAE0),
    fg = Color(0xFF000000),
    fgSecondary = Color(0xB8000000),
    fgMuted = Color(0x78000000),
    fgInverted = Color(0xFFFFFFFF),
    accentBg = Color(0xFF000000),
    accentFg = Color(0xFFFFFFFF),
    divider = Color(0x18000000),
    glassTint = Color(0xFFF4F4F6),
    glassBaseAlpha = 0.42f,
    cardFill = listOf(Color(0xB8FFFFFF), Color(0x88F8F8FA), Color(0x72F0F0F4)),
    cardRim = listOf(Color(0xE6FFFFFF), Color(0x24000000), Color(0x16000000), Color(0x36000000)),
    softRim = listOf(Color(0xCCFFFFFF), Color(0x1E000000), Color(0x12000000), Color(0x2E000000)),
    strongGlassFill = listOf(Color(0xCCFFFFFF), Color(0x99F4F4F6), Color(0x80EAEAEF)),
    dockTint = Color(0xFFEEEEF2),
    dockFill = listOf(Color(0xA6FFFFFF), Color(0x8AECECF0), Color(0x96E4E4E8)),
    dockActivePill = listOf(Color(0xE8FFFFFF), Color(0xC8F4F4F6), Color(0xB8E4E4E7)),
    activePillFill = listOf(Color(0xFF18181B), Color(0xFF09090B), Color(0xFF000000)),
    activePillFg = Color(0xFFFFFFFF),
    fieldBg = Color(0x0C000000),
    fieldFocusedBg = Color(0x14000000),
    fieldBorder = Color(0x1F000000),
    fieldFocusedBorder = Color(0xCC000000),
    dialogFill = listOf(Color(0xFAFFFFFF), Color(0xFAF2F2F5)),
    danger = Color(0xFF18181B),
)

val LocalMonoPalette = compositionLocalOf { DarkMonoPalette }
val LocalIsDarkTheme = compositionLocalOf { true }

private val MonoDarkScheme = darkColorScheme(
    primary = Color.White,
    secondary = Color(0xFFD4D4D8),
    background = Color.Black,
    surface = Color(0xFF0A0A0A),
    surfaceVariant = Color(0xFF141414),
    onPrimary = Color.Black,
    onSecondary = Color.Black,
    onBackground = Color.White,
    onSurface = Color.White,
    onSurfaceVariant = Color(0xB8FFFFFF),
)

private val MonoLightScheme = lightColorScheme(
    primary = Color.Black,
    secondary = Color(0xFF3F3F46),
    background = Color.White,
    surface = Color(0xFFF4F4F5),
    surfaceVariant = Color(0xFFE4E4E7),
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = Color.Black,
    onSurface = Color.Black,
    onSurfaceVariant = Color(0xB8000000),
)

private fun buildTypography(primary: Color, secondary: Color) = Typography(
    headlineLarge = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp, color = primary),
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, color = primary),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp, color = primary),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = primary),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, color = primary),
    bodyMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, color = secondary),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp, color = secondary),
)

@Composable
fun ShazamTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    val palette = if (isDark) DarkMonoPalette else LightMonoPalette
    val colorScheme = if (isDark) MonoDarkScheme else MonoLightScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    CompositionLocalProvider(
        LocalMonoPalette provides palette,
        LocalIsDarkTheme provides isDark,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildTypography(palette.fg, palette.fgSecondary),
            content = content,
        )
    }
}
