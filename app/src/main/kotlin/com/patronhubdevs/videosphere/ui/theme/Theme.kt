package com.patronhubdevs.videosphere.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.patronhubdevs.videosphere.core.model.ThemeMode

private val Accent = Color(0xFF4FC3F7)
private val AccentDark = Color(0xFF0277BD)

private val LightScheme = lightColorScheme(
    primary = AccentDark, onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBFF), onPrimaryContainer = Color(0xFF001E2E),
    secondary = Color(0xFF4F616E), tertiary = Color(0xFF6A5778),
    background = Color(0xFFF8FAFC), surface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFFDDE3EA),
)

private val DarkScheme = darkColorScheme(
    primary = Accent, onPrimary = Color(0xFF00344B),
    primaryContainer = Color(0xFF004C6C), onPrimaryContainer = Color(0xFFCDEBFF),
    secondary = Color(0xFFB6C9D8), tertiary = Color(0xFFD7BEE4),
    background = Color(0xFF0F1115), surface = Color(0xFF0F1115),
    surfaceVariant = Color(0xFF3F484F),
)

/** True-black surfaces for OLED panels; containers stay a hair above black so cards remain distinguishable. */
private val AmoledScheme = DarkScheme.copy(
    background = Color.Black, surface = Color.Black,
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF101010), surfaceContainerHigh = Color(0xFF181818),
    surfaceContainerHighest = Color(0xFF202020),
    surfaceVariant = Color(0xFF252A2E),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
)

@Composable
fun VideoSphereTheme(mode: ThemeMode, dynamicColor: Boolean, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val ctx = LocalContext.current
    val scheme: ColorScheme = when {
        mode == ThemeMode.AMOLED -> AmoledScheme
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkScheme
        else -> LightScheme
    }
    MaterialTheme(colorScheme = scheme, shapes = AppShapes, content = content)
}
