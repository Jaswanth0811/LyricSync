package com.shazam.clone.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ShazamColors {
    val PrimaryBlue = Color(0xFF0088FF)
    val ElectricCyan = Color(0xFF00B8FF)
    val DeepBlue = Color(0xFF0048DC)
    val MidnightBlue = Color(0xFF001A44)
    val TrueBlack = Color(0xFF000000)
    val SurfaceDark = Color(0xFF0C0C0E)
    val CardDark = Color(0xFF16161A)
    val CardElevated = Color(0xFF1F1F24)
    val GlassWhite = Color(0x1EFFFFFF)
    val GlassWhiteStrong = Color(0x33FFFFFF)
    val GlassBorder = Color(0x28FFFFFF)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xB3FFFFFF)
    val TextTertiary = Color(0x6EFFFFFF)
    val SuccessGreen = Color(0xFF30D158)
    val DangerRed = Color(0xFFFF453A)
    val GoldAccent = Color(0xFFFFD60A)
}

private val ShazamDarkScheme = darkColorScheme(
    primary = ShazamColors.PrimaryBlue,
    secondary = ShazamColors.ElectricCyan,
    background = ShazamColors.TrueBlack,
    surface = ShazamColors.SurfaceDark,
    surfaceVariant = ShazamColors.CardDark,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = ShazamColors.TextPrimary,
    onSurface = ShazamColors.TextPrimary,
    onSurfaceVariant = ShazamColors.TextSecondary,
)

private val ShazamTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp,
        color = Color.White,
    ),
    headlineMedium = TextStyle(
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
        color = Color.White,
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        color = Color.White,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = Color.White,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.Normal,
        color = Color.White,
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal,
        color = ShazamColors.TextSecondary,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp,
        color = ShazamColors.TextSecondary,
    ),
)

@Composable
fun ShazamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ShazamDarkScheme,
        typography = ShazamTypography,
        content = content,
    )
}
