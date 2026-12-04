package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.data.preferences.ThemeMode

@Immutable
data class PingzaChatColors(
    val headerBg: Color,
    val sentBubble: Color,
    val onSentBubble: Color,
    val receivedBubble: Color,
    val onReceivedBubble: Color,
    val bubbleBorder: Color,
    val avatarBg: Color,
    val actionBlue: Color,
    val activeGreen: Color,
    val seenTickTint: Color,
    val deliveredTickTint: Color,
    val queuedTint: Color,
    val isDark: Boolean
)

private val DarkChatColors = PingzaChatColors(
    headerBg = PingzaDarkHeader,
    sentBubble = PingzaDarkSentBubble,
    onSentBubble = Color(0xFFF8FAFC),
    receivedBubble = PingzaDarkReceivedBubble,
    onReceivedBubble = PingzaDarkTextPrimary,
    bubbleBorder = PingzaDarkBorder,
    avatarBg = PingzaDarkAvatarBg,
    actionBlue = PingzaMessengerBlue,
    activeGreen = PingzaEmeraldAccent,
    seenTickTint = PingzaSeenBlueDark,
    deliveredTickTint = Color(0xB3F8FAFC),
    queuedTint = PingzaAmberOffline,
    isDark = true
)

private val LightChatColors = PingzaChatColors(
    headerBg = PingzaLightHeader,
    sentBubble = PingzaLightSentBubble,
    onSentBubble = Color(0xFFFFFFFF),
    receivedBubble = PingzaLightReceivedBubble,
    onReceivedBubble = PingzaLightTextPrimary,
    bubbleBorder = PingzaLightBorder,
    avatarBg = PingzaLightAvatarBg,
    actionBlue = PingzaMessengerBlue,
    activeGreen = PingzaEmeraldAccent,
    seenTickTint = PingzaSeenBlueLight,
    deliveredTickTint = Color(0xCCFFFFFF),
    queuedTint = PingzaAmberOffline,
    isDark = false
)

val LocalPingzaChatColors = staticCompositionLocalOf { DarkChatColors }

private val DarkColorScheme = darkColorScheme(
    primary = PingzaEmeraldAccent,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF064E3B),
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = PingzaMessengerBlue,
    onSecondary = Color(0xFFFFFFFF),
    background = PingzaDarkBg,
    onBackground = PingzaDarkTextPrimary,
    surface = PingzaDarkSurface,
    onSurface = PingzaDarkTextPrimary,
    surfaceVariant = PingzaDarkReceivedBubble,
    onSurfaceVariant = PingzaDarkTextSecondary,
    outline = PingzaDarkBorder
)

private val LightColorScheme = lightColorScheme(
    primary = PingzaLightSentBubble,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = PingzaMessengerBlue,
    onSecondary = Color(0xFFFFFFFF),
    background = PingzaLightBg,
    onBackground = PingzaLightTextPrimary,
    surface = PingzaLightSurface,
    onSurface = PingzaLightTextPrimary,
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = PingzaLightTextSecondary,
    outline = PingzaLightBorder
)

@Composable
fun PingzaTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (useDark) DarkColorScheme else LightColorScheme
    val chatColors = if (useDark) DarkChatColors else LightChatColors

    CompositionLocalProvider(LocalPingzaChatColors provides chatColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
