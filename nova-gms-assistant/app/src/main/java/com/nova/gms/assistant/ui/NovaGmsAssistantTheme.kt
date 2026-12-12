package com.nova.gms.assistant.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Material Design 3 static palette (no dynamic color, since dynamically-
 * colored themes do not exist on Android 10–12, which is what the Nova 7i
 * ships). Colors are selected to read well on the Nova 7i's 6.4" 1080p LCD.
 */
val DarkScheme = darkColorScheme(
    primary = Color(0xFF4DD0E1),
    onPrimary = Color(0xFF00363D),
    secondary = Color(0xFF7F9FFF),
    onSecondary = Color(0xFF0E1A45),
    tertiary = Color(0xFF8D8DD5),
    background = Color(0xFF0F1014),
    onBackground = Color(0xFFE6E9EF),
    surface = Color(0xFF16181F),
    onSurface = Color(0xFFE6E9EF),
    surfaceVariant = Color(0xFF1F222C),
    onSurfaceVariant = Color(0xFFC4C9D6),
    outline = Color(0xFF3B3F4C),
    error = Color(0xFFFF7B72),
    onError = Color(0xFF3C0B07),
)

val LightScheme = lightColorScheme(
    primary = Color(0xFF006577),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF3B4E8C),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFF3A348F),
    background = Color(0xFFF6F7FA),
    onBackground = Color(0xFF15171B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF15171B),
    surfaceVariant = Color(0xFFEDEDF2),
    onSurfaceVariant = Color(0xFF3B3F4C),
    outline = Color(0xFFC9CDD6),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
)

@Composable
fun NovaGmsAssistantTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme()) DarkScheme else LightScheme
    MaterialTheme(colorScheme = scheme, content = content)
}
