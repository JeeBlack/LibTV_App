package com.libreplay.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BackgroundDark = Color(0xFF0F1115)
val SurfaceLowestDark = Color(0xFF0A0C0F)
val CardSurfaceDark = Color(0xFF1A1D24)
val CardSurfaceHigh = Color(0xFF22262F)
val SurfaceHighestDark = Color(0xFF2C313C)
val BorderDark = Color(0xFF2C313C)
val ElectricViolet = Color(0xFF7C5CFF)
val OnPrimaryDark = Color(0xFF0B0035)
val PrimaryContainerDark = Color(0xFF31009A)
val OnPrimaryContainerDark = Color(0xFFE6DEFF)
val AuroraCyan = Color(0xFF00E5FF)
val StatusOnline = Color(0xFF22C55E)
val StatusWarning = Color(0xFFF59E0B)
val StatusError = Color(0xFFFF5449)
val ErrorContainerDark = Color(0xFF93000A)
val OnErrorContainerDark = Color(0xFFFFDAD6)
val TextPrimary = Color(0xFFF0F2F7)
val TextMuted = Color(0xFFA8ADB8)
val OutlineMuted = Color(0xFF6E7485)

private val LibrePlayDarkScheme = darkColorScheme(
    primary = ElectricViolet,
    onPrimary = OnPrimaryDark,
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = OnPrimaryContainerDark,
    secondary = AuroraCyan,
    onSecondary = Color(0xFF001F24),
    background = BackgroundDark,
    onBackground = TextPrimary,
    surface = BackgroundDark,
    onSurface = TextPrimary,
    surfaceVariant = CardSurfaceDark,
    onSurfaceVariant = TextMuted,
    outline = OutlineMuted,
    outlineVariant = BorderDark,
    error = StatusError,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark
)

@Composable
fun LibrePlayTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LibrePlayDarkScheme,
        content = content
    )
}
