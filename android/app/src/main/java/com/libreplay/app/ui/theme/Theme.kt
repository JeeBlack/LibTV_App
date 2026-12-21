package com.libreplay.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BackgroundDark = Color(0xFF0D0F14)
val CardSurfaceDark = Color(0xFF161922)
val CardSurfaceHigh = Color(0xFF1E222E)
val BorderDark = Color(0xFF262B38)
val ElectricViolet = Color(0xFF7C5CFF)
val AuroraCyan = Color(0xFF00E5FF)
val StatusOnline = Color(0xFF22C55E)
val StatusWarning = Color(0xFFF59E0B)
val StatusError = Color(0xFFFF5449)
val TextPrimary = Color(0xFFF0F2F7)
val TextMuted = Color(0xFFA8ADB8)

private val LibrePlayDarkScheme = darkColorScheme(
    primary = ElectricViolet,
    onPrimary = Color(0xFF0B0035),
    secondary = AuroraCyan,
    onSecondary = Color(0xFF001F24),
    background = BackgroundDark,
    onBackground = TextPrimary,
    surface = BackgroundDark,
    onSurface = TextPrimary,
    surfaceVariant = CardSurfaceDark,
    onSurfaceVariant = TextMuted,
    outline = BorderDark,
    error = StatusError
)

@Composable
fun LibrePlayTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LibrePlayDarkScheme,
        content = content
    )
}
