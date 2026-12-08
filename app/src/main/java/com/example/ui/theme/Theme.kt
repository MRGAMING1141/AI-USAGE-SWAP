package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.domain.model.FontSizeScale
import com.example.domain.model.ThemeMode

data class ClaudeSwitchExtendedColors(
    val geminiAccent: Color,
    val geminiContainer: Color,
    val claudeAccent: Color,
    val claudeContainer: Color,
    val chatgptAccent: Color,
    val chatgptContainer: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
)

val LocalExtendedColors = staticCompositionLocalOf {
    ClaudeSwitchExtendedColors(
        geminiAccent = GeminiCobaltLight,
        geminiContainer = GeminiContainerLight,
        claudeAccent = ClaudeTerracottaLight,
        claudeContainer = ClaudeContainerLight,
        chatgptAccent = ChatGptTealLight,
        chatgptContainer = ChatGptContainerLight,
        success = StatusEmeraldLight,
        warning = StatusAmberLight,
        danger = StatusCrimsonLight,
    )
}

private val LightColors = lightColorScheme(
    primary = GeminiCobaltLight,
    onPrimary = Color.White,
    primaryContainer = GeminiContainerLight,
    onPrimaryContainer = Color(0xFF0A2A5E),
    secondary = ClaudeTerracottaLight,
    onSecondary = Color.White,
    secondaryContainer = ClaudeContainerLight,
    onSecondaryContainer = Color(0xFF4F1D0C),
    tertiary = StatusEmeraldLight,
    onTertiary = Color.White,
    background = AlabasterBg,
    onBackground = InkSlate,
    surface = PorcelainSurface,
    onSurface = InkSlate,
    surfaceVariant = WarmStoneContainer,
    onSurfaceVariant = MutedSlate,
    surfaceContainerLowest = PorcelainSurface,
    surfaceContainerLow = Color(0xFFF6F4EE),
    surfaceContainer = WarmStoneContainer,
    surfaceContainerHigh = SoftStoneVariant,
    outline = SubtleOutlineLight,
    outlineVariant = Color(0xFFE7E3DA),
    error = StatusCrimsonLight,
    onError = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = GeminiCobaltDark,
    onPrimary = Color(0xFF082046),
    primaryContainer = GeminiContainerDark,
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = ClaudeTerracottaDark,
    onSecondary = Color(0xFF441809),
    secondaryContainer = ClaudeContainerDark,
    onSecondaryContainer = Color(0xFFFFD8C9),
    tertiary = StatusEmeraldDark,
    onTertiary = Color(0xFF073122),
    background = ObsidianBg,
    onBackground = WarmIvory,
    surface = CharcoalSurface,
    onSurface = WarmIvory,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = MutedSilver,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = CharcoalSurface,
    surfaceContainer = ElevatedSlate,
    surfaceContainerHigh = HighSlate,
    outline = SubtleOutlineDark,
    outlineVariant = Color(0xFF28303D),
    error = StatusCrimsonDark,
    onError = Color(0xFF4A0E0E),
)

private val ClaudeSwitchShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun ClaudeSwitchTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    fontSizeScale: FontSizeScale = FontSizeScale.STANDARD,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colors = if (isDark) DarkColors else LightColors
    val extended = if (isDark) {
        ClaudeSwitchExtendedColors(
            geminiAccent = GeminiCobaltDark,
            geminiContainer = GeminiContainerDark,
            claudeAccent = ClaudeTerracottaDark,
            claudeContainer = ClaudeContainerDark,
            chatgptAccent = ChatGptTealDark,
            chatgptContainer = ChatGptContainerDark,
            success = StatusEmeraldDark,
            warning = StatusAmberDark,
            danger = StatusCrimsonDark,
        )
    } else {
        ClaudeSwitchExtendedColors(
            geminiAccent = GeminiCobaltLight,
            geminiContainer = GeminiContainerLight,
            claudeAccent = ClaudeTerracottaLight,
            claudeContainer = ClaudeContainerLight,
            chatgptAccent = ChatGptTealLight,
            chatgptContainer = ChatGptContainerLight,
            success = StatusEmeraldLight,
            warning = StatusAmberLight,
            danger = StatusCrimsonLight,
        )
    }

    CompositionLocalProvider(LocalExtendedColors provides extended) {
        MaterialTheme(
            colorScheme = colors,
            typography = buildClaudeSwitchTypography(fontSizeScale.multiplier),
            shapes = ClaudeSwitchShapes,
            content = content,
        )
    }
}

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    ClaudeSwitchTheme(
        themeMode = if (darkTheme) ThemeMode.DARK else ThemeMode.LIGHT,
        content = content,
    )
}
