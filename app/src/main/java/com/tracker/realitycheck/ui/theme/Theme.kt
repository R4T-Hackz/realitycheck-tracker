package com.tracker.realitycheck.ui.theme

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.ContrastLevel
import com.tracker.realitycheck.model.ThemeMode

val LocalIsDarkTheme = compositionLocalOf { true }
val LocalContrastLevel = compositionLocalOf { ContrastLevel.STANDARD }

// Desaturated, calm semantic tokens (never raw #FFFFFF or neon)
val CalmEmeraldDark = Color(0xFF6BBF9B)
val CalmEmeraldLight = Color(0xFF0F766E)
val CalmAmberDark = Color(0xFFD9AE64)
val CalmAmberLight = Color(0xFFB45309)
val CalmRoseDark = Color(0xFFD9828B)
val CalmRoseLight = Color(0xFFBE123C)
val CalmSlateAccentDark = Color(0xFF8AB4D8)
val CalmSlateAccentLight = Color(0xFF1D4ED8)

private fun buildCharcoalDarkScheme(contrast: ContrastLevel) = darkColorScheme(
    // Monochrome & restrained primary reserved for dominant CTA / active indicator
    primary = Color(0xFFE4E4E7),
    onPrimary = Color(0xFF18181B),
    primaryContainer = Color(0xFF27272A),
    onPrimaryContainer = Color(0xFFE4E4E7),
    secondary = CalmSlateAccentDark,
    onSecondary = Color(0xFF121820),
    secondaryContainer = Color(0xFF232830),
    onSecondaryContainer = Color(0xFFD6DEE8),
    tertiary = CalmEmeraldDark,
    onTertiary = Color(0xFF10221B),
    // Charcoal surface hierarchy (#121212 -> #1A1A1D -> #222226 -> #2A2A2F), avoiding #000000 halation
    background = Color(0xFF121212),
    onBackground = if (contrast == ContrastLevel.HIGH) Color(0xFFF0F0F2) else Color(0xFFE2E2E6),
    surface = Color(0xFF18181B),
    onSurface = if (contrast == ContrastLevel.HIGH) Color(0xFFF0F0F2) else Color(0xFFE2E2E6),
    surfaceContainerLowest = Color(0xFF121212),
    surfaceContainerLow = Color(0xFF1A1A1D),
    surfaceContainer = Color(0xFF1E1E22),
    surfaceContainerHigh = Color(0xFF252529),
    surfaceContainerHighest = Color(0xFF2C2C32),
    surfaceVariant = Color(0xFF222226),
    onSurfaceVariant = when (contrast) {
        ContrastLevel.STANDARD -> Color(0xFFA1A1AA) // >= 5.5:1 on #1E1E22
        ContrastLevel.MEDIUM -> Color(0xFFB4B4BD)
        ContrastLevel.HIGH -> Color(0xFFD4D4D8)
    },
    outline = when (contrast) {
        ContrastLevel.STANDARD -> Color(0xFF34343B)
        ContrastLevel.MEDIUM -> Color(0xFF52525B)
        ContrastLevel.HIGH -> Color(0xFF71717A)
    },
    outlineVariant = Color(0xFF2A2A30),
    // Static error token so dynamic/monochrome themes never obscure warnings
    error = CalmRoseDark,
    onError = Color(0xFF2C1014)
)

private fun buildCalmLightScheme(contrast: ContrastLevel) = lightColorScheme(
    primary = Color(0xFF18181B),
    onPrimary = Color(0xFFFAFAFA),
    primaryContainer = Color(0xFFE4E4E7),
    onPrimaryContainer = Color(0xFF18181B),
    secondary = CalmSlateAccentLight,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF1E293B),
    tertiary = CalmEmeraldLight,
    onTertiary = Color(0xFFFFFFFF),
    // Neutral tone-98 off-white canvas
    background = Color(0xFFFAFAFA),
    onBackground = Color(0xFF18181B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF18181B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F6F7),
    surfaceContainer = Color(0xFFF1F2F4),
    surfaceContainerHigh = Color(0xFFEAECEF),
    surfaceContainerHighest = Color(0xFFE2E5EA),
    surfaceVariant = Color(0xFFF1F2F4),
    onSurfaceVariant = when (contrast) {
        ContrastLevel.STANDARD -> Color(0xFF52525B) // >= 7:1 on #FAFAFA
        ContrastLevel.MEDIUM -> Color(0xFF3F3F46)
        ContrastLevel.HIGH -> Color(0xFF27272A)
    },
    outline = when (contrast) {
        ContrastLevel.STANDARD -> Color(0xFFD4D4D8)
        ContrastLevel.MEDIUM -> Color(0xFFA1A1AA)
        ContrastLevel.HIGH -> Color(0xFF71717A)
    },
    outlineVariant = Color(0xFFE4E4E7),
    error = CalmRoseLight,
    onError = Color.White
)

private val TrackerTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp, // ~1.27x
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp, // ~1.3x
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 21.sp, // ~1.31x
        fontWeight = FontWeight.SemiBold
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 19.sp, // ~1.35x
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 24.sp // 1.5x to prevent dark-mode halation
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 21.sp // 1.5x
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 18.sp // 1.5x
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    )
)

/**
 * Tabular numeral text styling for live timers, elapsed clocks, percentages, and durations.
 */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

@Composable
fun calmHairlineBorder(): BorderStroke =
    BorderStroke(1.dp, MaterialTheme.colorScheme.outline)

@Composable
fun categoryDisplayColor(category: ActivityCategory): Color {
    val isDark = LocalIsDarkTheme.current
    // Desaturated by ~15-25% in dark mode to eliminate chromatic vibration on charcoal
    return if (isDark) {
        when (category) {
            ActivityCategory.WORK_PRODUCTIVITY -> Color(0xFF7B9FD3)
            ActivityCategory.LEARNING_READING -> Color(0xFF66B3A8)
            ActivityCategory.COMMUNICATION -> Color(0xFFA08CD1)
            ActivityCategory.SOCIAL_MEDIA -> Color(0xFFC980A3)
            ActivityCategory.VIDEO_ENTERTAINMENT -> Color(0xFFD1926E)
            ActivityCategory.GAMING -> Color(0xFFCD7A7A)
            ActivityCategory.BROWSING_UTILITIES -> Color(0xFF888CC7)
            ActivityCategory.OTHER -> Color(0xFF8E97A4)
        }
    } else {
        Color(category.colorHex)
    }
}

@Composable
fun RealityCheckTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    contrastLevel: ContrastLevel = ContrastLevel.STANDARD,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val scheme = if (useDark) {
        buildCharcoalDarkScheme(contrastLevel)
    } else {
        buildCalmLightScheme(contrastLevel)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !useDark
                isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    CompositionLocalProvider(
        LocalIsDarkTheme provides useDark,
        LocalContrastLevel provides contrastLevel
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = TrackerTypography,
            content = content
        )
    }
}
