package io.github.kry4onok.mediahub.client.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val colors =
    lightColorScheme(
        primary = Color(0xFF156A60),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD1ECE6),
        onPrimaryContainer = Color(0xFF123D35),
        secondary = Color(0xFF52645F),
        background = Color(0xFFF7F9F7),
        surface = Color(0xFFF7F9F7),
        onSurface = Color(0xFF1D2925),
        surfaceVariant = Color(0xFFE2E9E4),
        onSurfaceVariant = Color(0xFF46534C),
        outline = Color(0xFF73847C),
        error = Color(0xFFB3261E),
    )

@Composable
fun MediaHubTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
