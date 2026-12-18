package com.findmydevices.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// 日光冷矿灰精密仪器色板
val InstrumentCanvas = Color(0xFFF3F4F6)
val InstrumentSurface = Color(0xFFFFFFFF)
val InstrumentSurfaceSubtle = Color(0xFFE9ECF1)
val InstrumentDivider = Color(0xFFE2E6EC)

val InkPrimary = Color(0xFF11161D)
val InkSecondary = Color(0xFF5B6573)
val InkTertiary = Color(0xFF8C95A3)

val SignalCobalt = Color(0xFF1C5CFF)
val ProximityEmerald = Color(0xFF0F9D58)
val CautionAmber = Color(0xFFC97A00)
val DangerCrimson = Color(0xFFC93434)

private val FindMyDevicesColorScheme = lightColorScheme(
    primary = SignalCobalt,
    onPrimary = Color.White,
    secondary = ProximityEmerald,
    onSecondary = Color.White,
    tertiary = CautionAmber,
    onTertiary = Color.White,
    error = DangerCrimson,
    onError = Color.White,
    background = InstrumentCanvas,
    onBackground = InkPrimary,
    surface = InstrumentSurface,
    onSurface = InkPrimary,
    surfaceVariant = InstrumentSurfaceSubtle,
    onSurfaceVariant = InkSecondary,
    outline = InstrumentDivider,
    outlineVariant = InstrumentDivider,
)

@Composable
fun FindMyDevicesTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FindMyDevicesColorScheme,
        content = content,
    )
}
