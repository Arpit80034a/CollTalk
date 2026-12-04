package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Immutable
data class CollTalkExtendedColors(
    val isDark: Boolean,
    val primarySoft: Color,
    val secondaryBackground: Color,
    val divider: Color,
    val textSecondary: Color,
    val sentBubble: Color,
    val receivedBubble: Color,
    val chatCanvas: Color,
    val officialAccent: Color,
    val officialSoft: Color,
    val tealAccent: Color,
    val tealSoft: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val chipUnselected: Color,
    val wordmarkColl: Color,
    val wordmarkTalk: Color,
    val elevatedSurface: Color
)

val LightExtendedColors = CollTalkExtendedColors(
    isDark = false,
    primarySoft = BrandPrimaryLight,
    secondaryBackground = LightSecondaryBackground,
    divider = LightBorder,
    textSecondary = LightTextSecondary,
    sentBubble = LightBubbleSent,
    receivedBubble = LightBubbleReceived,
    chatCanvas = LightChatCanvas,
    officialAccent = OfficialBlue,
    officialSoft = OfficialBlueSoft,
    tealAccent = BrandSecondaryTeal,
    tealSoft = BrandSecondaryTealSoft,
    success = SemanticSuccess,
    warning = SemanticWarning,
    error = SemanticError,
    chipUnselected = LightSurfaceVariant,
    wordmarkColl = BrandCharcoal,
    wordmarkTalk = BrandPrimary,
    elevatedSurface = LightBackground
)

val DarkExtendedColors = CollTalkExtendedColors(
    isDark = true,
    primarySoft = Color(0xFF232255),
    secondaryBackground = DarkSurface,
    divider = DarkBorder,
    textSecondary = DarkTextSecondary,
    sentBubble = DarkBubbleSent,
    receivedBubble = DarkBubbleReceived,
    chatCanvas = DarkChatCanvas,
    officialAccent = Color(0xFF60A5FA),
    officialSoft = OfficialBlueDarkSoft,
    tealAccent = BrandSecondaryTeal,
    tealSoft = Color(0xFF133B39),
    success = Color(0xFF22C55E),
    warning = SemanticWarning,
    error = Color(0xFFF87171),
    chipUnselected = DarkSurfaceVariant,
    wordmarkColl = Color(0xFFF9FAFB),
    wordmarkTalk = BrandLavender,
    elevatedSurface = DarkSurfaceElevated
)

val LocalCollTalkColors = staticCompositionLocalOf { LightExtendedColors }

val CollTalkLightColorScheme = lightColorScheme(
    primary = BrandPrimary,
    onPrimary = Color.White,
    primaryContainer = BrandPrimaryLight,
    onPrimaryContainer = BrandPrimaryDark,
    secondary = BrandSecondaryTeal,
    onSecondary = Color.White,
    secondaryContainer = BrandSecondaryTealSoft,
    onSecondaryContainer = Color(0xFF0F766E),
    tertiary = BrandViolet,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightBackground,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSecondaryBackground,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLow = LightSecondaryBackground,
    surfaceContainer = LightSecondaryBackground,
    surfaceContainerHigh = LightSurfaceVariant,
    outline = LightBorder,
    outlineVariant = Color(0xFFECEEF4),
    error = SemanticError,
    onError = Color.White
)

val CollTalkDarkColorScheme = darkColorScheme(
    primary = BrandLavenderBright,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF25235A),
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = BrandSecondaryTeal,
    onSecondary = DarkBackground,
    secondaryContainer = Color(0xFF133B39),
    onSecondaryContainer = Color(0xFF5EEAD4),
    tertiary = Color(0xFFA78BFA),
    onTertiary = DarkBackground,
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceElevated,
    surfaceContainerHigh = DarkSurfaceVariant,
    outline = DarkBorder,
    outlineVariant = Color(0xFF1E273B),
    error = Color(0xFFF87171),
    onError = DarkBackground
)

@Composable
fun resolveDarkTheme(themeMode: ThemeMode): Boolean {
    val systemDark = isSystemInDarkTheme()
    return when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
}

@Composable
fun CollTalkTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    updateSystemBars: Boolean = true,
    content: @Composable () -> Unit
) {
    val useDark = resolveDarkTheme(themeMode)
    val colorScheme = if (useDark) CollTalkDarkColorScheme else CollTalkLightColorScheme
    val extendedColors = if (useDark) DarkExtendedColors else LightExtendedColors

    val view = LocalView.current
    if (updateSystemBars && !view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    CompositionLocalProvider(LocalCollTalkColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CollTalkTypography,
            shapes = CollTalkShapes,
            content = content
        )
    }
}

@Composable
fun CollTalkTheme(
    themeMode: String,
    content: @Composable () -> Unit
) {
    CollTalkTheme(
        themeMode = ThemeMode.fromStorageKey(themeMode),
        updateSystemBars = true,
        content = content
    )
}
