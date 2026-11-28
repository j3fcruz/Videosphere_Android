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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.patronhubdevs.videosphere.core.model.ThemeMode

// ---- Design tokens: one place for colours, status colours, typography and shapes. Brand: navy surfaces, blue accent, violet tertiary. ----

private val LightScheme = lightColorScheme(
    primary = Color(0xFF1F5FD1), onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E5FF), onPrimaryContainer = Color(0xFF00184A),
    secondary = Color(0xFF4A5878), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE3F6), onSecondaryContainer = Color(0xFF05122E),
    tertiary = Color(0xFF6D45C9), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE9DDFF), onTertiaryContainer = Color(0xFF22005C),
    background = Color(0xFFF7F9FC), onBackground = Color(0xFF181C24),
    surface = Color(0xFFF7F9FC), onSurface = Color(0xFF181C24),
    surfaceVariant = Color(0xFFE1E5EF), onSurfaceVariant = Color(0xFF444B5C),
    outline = Color(0xFF747B8E), outlineVariant = Color(0xFFC6CBD8),
    error = Color(0xFFBA1A1A), onError = Color.White, errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF1F4FA), surfaceContainer = Color(0xFFEBEEF5),
    surfaceContainerHigh = Color(0xFFE5E9F1), surfaceContainerHighest = Color(0xFFDFE3EC),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF8CB4FF), onPrimary = Color(0xFF002F6C),
    primaryContainer = Color(0xFF1F4488), onPrimaryContainer = Color(0xFFD9E5FF),
    secondary = Color(0xFFB9C3E8), onSecondary = Color(0xFF222C49),
    secondaryContainer = Color(0xFF39425F), onSecondaryContainer = Color(0xFFDDE3F6),
    tertiary = Color(0xFFC9B6FF), onTertiary = Color(0xFF38108F),
    tertiaryContainer = Color(0xFF4F2BAE), onTertiaryContainer = Color(0xFFE9DDFF),
    background = Color(0xFF0B111C), onBackground = Color(0xFFE3E6F0),
    surface = Color(0xFF0B111C), onSurface = Color(0xFFE3E6F0),
    surfaceVariant = Color(0xFF232B3E), onSurfaceVariant = Color(0xFFC3C9DB),
    outline = Color(0xFF8C93A8), outlineVariant = Color(0xFF3A4258),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    surfaceContainerLowest = Color(0xFF080D17), surfaceContainerLow = Color(0xFF101726), surfaceContainer = Color(0xFF141B2B),
    surfaceContainerHigh = Color(0xFF1B2336), surfaceContainerHighest = Color(0xFF232C41),
)

/** True-black surfaces for OLED panels; containers stay a hair above black so cards remain distinguishable. */
private val AmoledScheme = DarkScheme.copy(
    background = Color.Black, surface = Color.Black,
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF101010), surfaceContainerHigh = Color(0xFF181818),
    surfaceContainerHighest = Color(0xFF202020),
    surfaceVariant = Color(0xFF252A2E),
)

/** Semantic status colours that Material 3 does not provide. Always pair with an icon or text: never colour alone. */
@Immutable
data class StatusColors(
    val success: Color, val onSuccess: Color, val successContainer: Color, val onSuccessContainer: Color,
    val warning: Color, val onWarning: Color, val warningContainer: Color, val onWarningContainer: Color,
    val info: Color, val onInfo: Color, val infoContainer: Color, val onInfoContainer: Color,
)

private val LightStatus = StatusColors(
    Color(0xFF1B7A43), Color.White, Color(0xFFCFF1DB), Color(0xFF00210F),
    Color(0xFF8A5A00), Color.White, Color(0xFFFFE7B3), Color(0xFF2B1A00),
    Color(0xFF1F5FD1), Color.White, Color(0xFFD9E5FF), Color(0xFF00184A),
)
private val DarkStatus = StatusColors(
    Color(0xFF7FD6A0), Color(0xFF00391C), Color(0xFF14522E), Color(0xFFCFF1DB),
    Color(0xFFFFC85C), Color(0xFF3F2A00), Color(0xFF5E4100), Color(0xFFFFE7B3),
    Color(0xFF8CB4FF), Color(0xFF002F6C), Color(0xFF1F4488), Color(0xFFD9E5FF),
)

val LocalStatusColors = staticCompositionLocalOf { LightStatus }

/** Typography scale with explicit sizes, line heights and tracking (system font, scales with the user's font size). */
private val AppTypography = Typography(
    displaySmall = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.15.sp),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.25.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.2.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.3.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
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
    CompositionLocalProvider(LocalStatusColors provides (if (dark) DarkStatus else LightStatus)) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = content)
    }
}
