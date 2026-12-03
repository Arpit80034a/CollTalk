package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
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
    val chipUnselected: Color
)

private val LightExtendedColors = CollTalkExtendedColors(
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
    chipUnselected = LightSurfaceVariant
)

private val DarkExtendedColors = CollTalkExtendedColors(
    isDark = true,
    primarySoft = Color(0xFF232158),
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
    chipUnselected = DarkSurfaceElevated
)

val LocalCollTalkColors = staticCompositionLocalOf { LightExtendedColors }

private val CollTalkLightColorScheme = lightColorScheme(
    primary = BrandPrimary,
    onPrimary = Color.White,
    primaryContainer = BrandPrimaryLight,
    onPrimaryContainer = BrandPrimaryDark,
    secondary = BrandSecondaryTeal,
    onSecondary = Color.White,
    secondaryContainer = BrandSecondaryTealSoft,
    onSecondaryContainer = Color(0xFF0F766E),
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightBackground,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSecondaryBackground,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    outlineVariant = Color(0xFFF0F1F5),
    error = SemanticError,
    onError = Color.White
)

private val CollTalkDarkColorScheme = darkColorScheme(
    primary = Color(0xFF7B74FF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF272462),
    onPrimaryContainer = Color(0xFFE0DEFF),
    secondary = BrandSecondaryTeal,
    onSecondary = DarkBackground,
    secondaryContainer = Color(0xFF133B39),
    onSecondaryContainer = Color(0xFF5EEAD4),
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkBorder,
    outlineVariant = Color(0xFF1F2738),
    error = Color(0xFFF87171),
    onError = DarkBackground
)

private val CollTalkShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun CollTalkTheme(
    themeMode: String = "system",
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }

    val colorScheme = if (useDark) CollTalkDarkColorScheme else CollTalkLightColorScheme
    val extendedColors = if (useDark) DarkExtendedColors else LightExtendedColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !useDark
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !useDark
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
