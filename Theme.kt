package com.akshayai.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val ObsidianNavy = Color(0xFF040914)
val DeepSurfaceBlue = Color(0xFF0A152B)
val ElevatedNavy = Color(0xFF102142)
val CobaltAccent = Color(0xFF2563EB)
val SkyAccent = Color(0xFF38BDF8)
val SlateBorder = Color(0xFF1D355F)
val TextPrimary = Color(0xFFF1F5F9)
val TextMuted = Color(0xFF94A3B8)
val VerifiedGreen = Color(0xFF22C55E)
val WarningAmber = Color(0xFFF59E0B)
val DangerRed = Color(0xFFEF4444)

private val AkshayDarkColorScheme = darkColorScheme(
    primary = CobaltAccent,
    onPrimary = Color.White,
    secondary = SkyAccent,
    onSecondary = ObsidianNavy,
    background = ObsidianNavy,
    onBackground = TextPrimary,
    surface = DeepSurfaceBlue,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedNavy,
    onSurfaceVariant = TextMuted,
    outline = SlateBorder,
    error = DangerRed
)

@Composable
fun AkshayAiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AkshayDarkColorScheme,
        content = content
    )
}
