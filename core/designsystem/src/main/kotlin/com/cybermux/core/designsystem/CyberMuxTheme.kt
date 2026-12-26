package com.cybermux.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cybermux.core.model.AppThemeMode

/**
 * CyberMux signature dual-theme palette:
 * - Dark Mode: Deep Black & Charcoal + Premium Cyber Orange
 * - Light Mode: Crisp Pure White + Soft Modern Bubblegum Green
 */
object CyberPalette {
    // ----------------------------------------------------------------- Dark Mode: Black + Orange
    val PitchBlack = Color(0xFF08080A)
    val CharcoalSurface = Color(0xFF121216)
    val ElevatedDarkCard = Color(0xFF1B1B21)
    val DarkHairline = Color(0xFF2B2B34)
    val DarkOrangeBorder = Color(0x40FF6B1A)

    val CyberOrange = Color(0xFFFF6B1A)
    val CyberOrangeGlow = Color(0xFFFF8E47)
    val CyberOrangeMuted = Color(0xFF33190A)

    val DarkConnected = Color(0xFF22C55E)
    val DarkConnecting = Color(0xFFF59E0B)
    val DarkError = Color(0xFFEF4444)

    val TextPrimaryDark = Color(0xFFF6F6F9)
    val TextSecondaryDark = Color(0xFF9E9FA9)

    // ----------------------------------------------------------------- Light Mode: White + Bubblegum Green
    val CrispWhiteBg = Color(0xFFF8FCFA)
    val PureWhiteSurface = Color(0xFFFFFFFF)
    val MintSoftSurface = Color(0xFFECF8F2)
    val LightHairline = Color(0xFFD6EDE1)
    val LightMintBorder = Color(0x552BB67D)

    // Soft, pleasant modern bubblegum green (not fluorescent)
    val BubblegumGreen = Color(0xFF2BB67D)
    val BubblegumGreenSoft = Color(0xFF47C992)
    val BubblegumContainer = Color(0xFFD9F4E8)

    val LightConnected = Color(0xFF1D9A66)
    val LightConnecting = Color(0xFFD97706)
    val LightError = Color(0xFFDC2626)

    val TextPrimaryLight = Color(0xFF111A16)
    val TextSecondaryLight = Color(0xFF53665E)

    // Brand Social Accents
    val YouTubeRed = Color(0xFFFF0033)
    val TelegramBlue = Color(0xFF26A5E4)
}

@Immutable
data class CyberExtendedColors(
    val isDark: Boolean,
    val canvasBackground: Color,
    val cardSurface: Color,
    val cardSecondary: Color,
    val cardBorder: Color,
    val accentPrimary: Color,
    val accentSecondary: Color,
    val connected: Color,
    val connecting: Color,
    val disconnected: Color,
    val error: Color,
    val youtubeAccent: Color,
    val telegramAccent: Color,
    val heroGlowStart: Color,
    val heroGlowEnd: Color
) {
    // Compatibility aliases so every module cleanly resolves to the new palette
    val glassSurface: Color get() = cardSurface
    val glassBorder: Color get() = cardBorder
    val accentCyan: Color get() = accentPrimary
    val accentIndigo: Color get() = accentSecondary
}

private val DarkExtended = CyberExtendedColors(
    isDark = true,
    canvasBackground = CyberPalette.PitchBlack,
    cardSurface = CyberPalette.CharcoalSurface,
    cardSecondary = CyberPalette.ElevatedDarkCard,
    cardBorder = CyberPalette.DarkHairline,
    accentPrimary = CyberPalette.CyberOrange,
    accentSecondary = CyberPalette.CyberOrangeGlow,
    connected = CyberPalette.DarkConnected,
    connecting = CyberPalette.DarkConnecting,
    disconnected = CyberPalette.CyberOrange,
    error = CyberPalette.DarkError,
    youtubeAccent = CyberPalette.YouTubeRed,
    telegramAccent = CyberPalette.TelegramBlue,
    heroGlowStart = Color(0xFF1A100A),
    heroGlowEnd = CyberPalette.PitchBlack
)

private val LightExtended = CyberExtendedColors(
    isDark = false,
    canvasBackground = CyberPalette.CrispWhiteBg,
    cardSurface = CyberPalette.PureWhiteSurface,
    cardSecondary = CyberPalette.MintSoftSurface,
    cardBorder = CyberPalette.LightHairline,
    accentPrimary = CyberPalette.BubblegumGreen,
    accentSecondary = CyberPalette.BubblegumGreenSoft,
    connected = CyberPalette.LightConnected,
    connecting = CyberPalette.LightConnecting,
    disconnected = CyberPalette.BubblegumGreen,
    error = CyberPalette.LightError,
    youtubeAccent = CyberPalette.YouTubeRed,
    telegramAccent = CyberPalette.TelegramBlue,
    heroGlowStart = Color(0xFFEAF8F1),
    heroGlowEnd = CyberPalette.CrispWhiteBg
)

val LocalCyberColors = staticCompositionLocalOf { DarkExtended }

private val CyberDarkScheme = darkColorScheme(
    primary = CyberPalette.CyberOrange,
    onPrimary = Color(0xFF140800),
    primaryContainer = CyberPalette.CyberOrangeMuted,
    onPrimaryContainer = Color(0xFFFFD6BF),
    secondary = CyberPalette.CyberOrangeGlow,
    onSecondary = Color(0xFF1A0A00),
    secondaryContainer = Color(0xFF261D18),
    onSecondaryContainer = Color(0xFFF3DDD1),
    tertiary = CyberPalette.DarkConnected,
    onTertiary = Color(0xFF00210E),
    background = CyberPalette.PitchBlack,
    onBackground = CyberPalette.TextPrimaryDark,
    surface = CyberPalette.CharcoalSurface,
    onSurface = CyberPalette.TextPrimaryDark,
    surfaceVariant = CyberPalette.ElevatedDarkCard,
    onSurfaceVariant = CyberPalette.TextSecondaryDark,
    error = CyberPalette.DarkError,
    onError = Color.White,
    outline = CyberPalette.DarkHairline
)

private val CyberLightScheme = lightColorScheme(
    primary = CyberPalette.BubblegumGreen,
    onPrimary = Color.White,
    primaryContainer = CyberPalette.BubblegumContainer,
    onPrimaryContainer = Color(0xFF0A3D28),
    secondary = CyberPalette.BubblegumGreenSoft,
    onSecondary = Color(0xFF083120),
    secondaryContainer = CyberPalette.MintSoftSurface,
    onSecondaryContainer = Color(0xFF124631),
    tertiary = CyberPalette.LightConnected,
    onTertiary = Color.White,
    background = CyberPalette.CrispWhiteBg,
    onBackground = CyberPalette.TextPrimaryLight,
    surface = CyberPalette.PureWhiteSurface,
    onSurface = CyberPalette.TextPrimaryLight,
    surfaceVariant = CyberPalette.MintSoftSurface,
    onSurfaceVariant = CyberPalette.TextSecondaryLight,
    error = CyberPalette.LightError,
    onError = Color.White,
    outline = CyberPalette.LightHairline
)

val CyberTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 19.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

val CyberShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CyberMuxTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> CyberDarkScheme
        else -> CyberLightScheme
    }
    val extended = if (useDark) DarkExtended else LightExtended

    CompositionLocalProvider(LocalCyberColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CyberTypography,
            shapes = CyberShapes,
            content = content
        )
    }
}
