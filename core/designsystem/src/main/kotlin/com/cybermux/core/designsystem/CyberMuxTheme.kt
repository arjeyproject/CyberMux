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

object CyberPalette {
    // Dark Obsidian Cybersecurity Palette (Original CyberMux Identity)
    val ObsidianBg = Color(0xFF060A13)
    val DeepNavySurface = Color(0xFF0D1526)
    val GlassSurfaceDark = Color(0xFF132038)
    val GlassBorderDark = Color(0x2200E5FF)

    val ElectricCyan = Color(0xFF00E5FF)
    val CyberEmerald = Color(0xFF00E676)
    val QuantumIndigo = Color(0xFF6C63FF)
    val PulseAmber = Color(0xFFFFB300)
    val AlertCoral = Color(0xFFFF5252)
    val YouTubeRed = Color(0xFFFF0033)

    val TextPrimaryDark = Color(0xFFF1F6FF)
    val TextSecondaryDark = Color(0xFF9FB2CC)

    // Light Crisp Technical Palette
    val IceBg = Color(0xFFF3F7FC)
    val PureSurface = Color(0xFFFFFFFF)
    val GlassSurfaceLight = Color(0xFFE9F1FA)
    val GlassBorderLight = Color(0x33007799)

    val SapphireTeal = Color(0xFF007799)
    val EmeraldDeep = Color(0xFF008F4C)
    val IndigoDeep = Color(0xFF4B42D6)
    val AmberDeep = Color(0xFFC77C00)
    val CoralDeep = Color(0xFFD32F2F)

    val TextPrimaryLight = Color(0xFF0B1424)
    val TextSecondaryLight = Color(0xFF4D607A)
}

@Immutable
data class CyberExtendedColors(
    val isDark: Boolean,
    val glassSurface: Color,
    val glassBorder: Color,
    val connected: Color,
    val connecting: Color,
    val disconnected: Color,
    val error: Color,
    val accentCyan: Color,
    val accentIndigo: Color,
    val youtubeAccent: Color,
    val heroGlowStart: Color,
    val heroGlowEnd: Color
)

private val DarkExtended = CyberExtendedColors(
    isDark = true,
    glassSurface = CyberPalette.GlassSurfaceDark,
    glassBorder = CyberPalette.GlassBorderDark,
    connected = CyberPalette.CyberEmerald,
    connecting = CyberPalette.PulseAmber,
    disconnected = CyberPalette.ElectricCyan,
    error = CyberPalette.AlertCoral,
    accentCyan = CyberPalette.ElectricCyan,
    accentIndigo = CyberPalette.QuantumIndigo,
    youtubeAccent = CyberPalette.YouTubeRed,
    heroGlowStart = Color(0xFF0B1A33),
    heroGlowEnd = Color(0xFF060A13)
)

private val LightExtended = CyberExtendedColors(
    isDark = false,
    glassSurface = CyberPalette.PureSurface,
    glassBorder = CyberPalette.GlassBorderLight,
    connected = CyberPalette.EmeraldDeep,
    connecting = CyberPalette.AmberDeep,
    disconnected = CyberPalette.SapphireTeal,
    error = CyberPalette.CoralDeep,
    accentCyan = CyberPalette.SapphireTeal,
    accentIndigo = CyberPalette.IndigoDeep,
    youtubeAccent = CyberPalette.YouTubeRed,
    heroGlowStart = Color(0xFFE3F2FD),
    heroGlowEnd = Color(0xFFF3F7FC)
)

val LocalCyberColors = staticCompositionLocalOf { DarkExtended }

private val CyberDarkScheme = darkColorScheme(
    primary = CyberPalette.ElectricCyan,
    onPrimary = Color(0xFF002026),
    primaryContainer = Color(0xFF003845),
    onPrimaryContainer = Color(0xFF9DF0FF),
    secondary = CyberPalette.QuantumIndigo,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF252159),
    onSecondaryContainer = Color(0xFFDAD7FF),
    tertiary = CyberPalette.CyberEmerald,
    onTertiary = Color(0xFF002914),
    background = CyberPalette.ObsidianBg,
    onBackground = CyberPalette.TextPrimaryDark,
    surface = CyberPalette.DeepNavySurface,
    onSurface = CyberPalette.TextPrimaryDark,
    surfaceVariant = CyberPalette.GlassSurfaceDark,
    onSurfaceVariant = CyberPalette.TextSecondaryDark,
    error = CyberPalette.AlertCoral,
    onError = Color.White,
    outline = Color(0xFF263854)
)

private val CyberLightScheme = lightColorScheme(
    primary = CyberPalette.SapphireTeal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEEFF),
    onPrimaryContainer = Color(0xFF002633),
    secondary = CyberPalette.IndigoDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4E2FF),
    onSecondaryContainer = Color(0xFF1A1466),
    tertiary = CyberPalette.EmeraldDeep,
    onTertiary = Color.White,
    background = CyberPalette.IceBg,
    onBackground = CyberPalette.TextPrimaryLight,
    surface = CyberPalette.PureSurface,
    onSurface = CyberPalette.TextPrimaryLight,
    surfaceVariant = CyberPalette.GlassSurfaceLight,
    onSurfaceVariant = CyberPalette.TextSecondaryLight,
    error = CyberPalette.CoralDeep,
    onError = Color.White,
    outline = Color(0xFFC5D5E8)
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
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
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
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp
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
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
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
