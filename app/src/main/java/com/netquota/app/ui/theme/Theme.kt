package com.netquota.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF0B1020)
val SurfaceCard = Color(0xFF131A2E)
val SurfaceElevated = Color(0xFF1B243E)
val BorderSubtle = Color(0xFF263252)

val AccentPrimary = Color(0xFF38BDF8)
val AccentSecondary = Color(0xFF6366F1)
val StatusHealthy = Color(0xFF22C55E)
val StatusWarning = Color(0xFFF59E0B)
val StatusDanger = Color(0xFFEF4444)

val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)

private val NetQuotaColorScheme = darkColorScheme(
    primary = AccentPrimary,
    secondary = AccentSecondary,
    background = BgDark,
    surface = SurfaceCard,
    surfaceVariant = SurfaceElevated,
    onPrimary = Color(0xFF06101C),
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary,
    error = StatusDanger,
    outline = BorderSubtle
)

@Composable
fun NetQuotaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NetQuotaColorScheme,
        content = content
    )
}
