package com.murmur.headphonecontrol.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.murmur.headphonecontrol.data.AppThemeMode

@Immutable
data class MurmurExtendedColors(
    val isDark: Boolean,
    val canvas: Color,
    val surfaceCard: Color,
    val surfaceRecessed: Color,
    val surfaceElevated: Color,
    val hairline: Color,
    val accentAnc: Color,
    val accentAmbient: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val danger: Color
)

private val StudioDarkExtended = MurmurExtendedColors(
    isDark = true,
    canvas = Color(0xFF14171C),
    surfaceCard = Color(0xFF1F242D),
    surfaceRecessed = Color(0xFF181C23),
    surfaceElevated = Color(0xFF2A313D),
    hairline = Color(0x1EFFFFFF),
    accentAnc = Color(0xFF2CB5A6),
    accentAmbient = Color(0xFFE0884B),
    textPrimary = Color(0xFFF2F5F8),
    textSecondary = Color(0xFFA4AEBC),
    textTertiary = Color(0xFF758090),
    danger = Color(0xFFE55B5B)
)

private val StudioLightExtended = MurmurExtendedColors(
    isDark = false,
    canvas = Color(0xFFF2F4F7),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceRecessed = Color(0xFFE9EDF2),
    surfaceElevated = Color(0xFFE2E7EE),
    hairline = Color(0x14000000),
    accentAnc = Color(0xFF0D8A7E),
    accentAmbient = Color(0xFFC86827),
    textPrimary = Color(0xFF111418),
    textSecondary = Color(0xFF5B6470),
    textTertiary = Color(0xFF8C95A2),
    danger = Color(0xFFC93636)
)

val LocalMurmurColors = staticCompositionLocalOf { StudioLightExtended }

private val StudioDarkScheme = darkColorScheme(
    primary = StudioDarkExtended.accentAnc,
    onPrimary = Color(0xFF06201D),
    secondary = StudioDarkExtended.accentAmbient,
    onSecondary = Color(0xFF281304),
    background = StudioDarkExtended.canvas,
    onBackground = StudioDarkExtended.textPrimary,
    surface = StudioDarkExtended.surfaceCard,
    onSurface = StudioDarkExtended.textPrimary,
    surfaceVariant = StudioDarkExtended.surfaceElevated,
    onSurfaceVariant = StudioDarkExtended.textSecondary,
    outline = Color(0xFF323946),
    error = StudioDarkExtended.danger
)

private val StudioLightScheme = lightColorScheme(
    primary = StudioLightExtended.accentAnc,
    onPrimary = Color.White,
    secondary = StudioLightExtended.accentAmbient,
    onSecondary = Color.White,
    background = StudioLightExtended.canvas,
    onBackground = StudioLightExtended.textPrimary,
    surface = StudioLightExtended.surfaceCard,
    onSurface = StudioLightExtended.textPrimary,
    surfaceVariant = StudioLightExtended.surfaceElevated,
    onSurfaceVariant = StudioLightExtended.textSecondary,
    outline = Color(0xFFD0D7E0),
    error = StudioLightExtended.danger
)

private val MurmurTypography = Typography(
    displayLarge = TextStyle(
        fontSize = 44.sp,
        lineHeight = 48.sp,
        fontWeight = FontWeight.Light,
        letterSpacing = (-1.2).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp
    ),
    labelSmall = TextStyle(
        fontSize = 10.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun MurmurTheme(
    themeMode: AppThemeMode = AppThemeMode.LIGHT,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val darkSystem = isSystemInDarkTheme()

    val isDark = when (themeMode) {
        AppThemeMode.STUDIO_DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.MATERIAL_YOU -> darkSystem
    }

    val colorScheme = when (themeMode) {
        AppThemeMode.STUDIO_DARK -> StudioDarkScheme
        AppThemeMode.LIGHT -> StudioLightScheme
        AppThemeMode.MATERIAL_YOU -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (darkSystem) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (darkSystem) StudioDarkScheme else StudioLightScheme
            }
        }
    }

    val extended = when (themeMode) {
        AppThemeMode.STUDIO_DARK -> StudioDarkExtended
        AppThemeMode.LIGHT -> StudioLightExtended
        AppThemeMode.MATERIAL_YOU -> (if (isDark) StudioDarkExtended else StudioLightExtended).copy(
            accentAnc = colorScheme.primary,
            accentAmbient = colorScheme.tertiary
        )
    }

    CompositionLocalProvider(LocalMurmurColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MurmurTypography,
            content = content
        )
    }
}
