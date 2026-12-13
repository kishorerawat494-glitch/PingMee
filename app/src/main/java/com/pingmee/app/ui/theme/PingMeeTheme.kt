package com.pingmee.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val light = lightColorScheme(
    primary = Color(0xFF6845A3),
    onPrimary = Color.White,
    onBackground = Color(0xFF282035),
    outlineVariant = Color(0xFFE4DCEF),
    secondaryContainer = Color(0xFFEDE7F6),
    onSecondaryContainer = Color(0xFF51317E),
    surfaceContainer = Color.White,
    surfaceContainerHighest = Color(0xFFF2EDF8),
    primaryContainer = Color(0xFFEDE7F6),
    onPrimaryContainer = Color(0xFF282035),
    background = Color(0xFFF7F5FA),
    surface = Color.White,
    onSurface = Color(0xFF282035),
    surfaceVariant = Color(0xFFF1EDF7),
    onSurfaceVariant = Color(0xFF615671),
)

private val dark = darkColorScheme(
    primary = Color(0xFFD5B9FF),
    surfaceContainer = Color(0xFF2B2239),
    surfaceContainerHighest = Color(0xFF362B46),
    outlineVariant = Color(0xFF504360),
    onPrimary = Color(0xFF282035),
    primaryContainer = Color(0xFF503261),
    onPrimaryContainer = Color(0xFFFFF5FF),
    background = Color(0xFF1D1425),
    surface = Color(0xFF25172E),
    onSurface = Color(0xFFFFF5FF),
    surfaceVariant = Color(0xFF493450),
    onSurfaceVariant = Color(0xFFCCB8D7),
)

@Composable
fun PingMeeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light, content = content)
}
