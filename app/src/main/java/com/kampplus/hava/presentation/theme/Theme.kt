package com.kampplus.hava.presentation.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF0B6BA8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD0E8FF),
    onPrimaryContainer = Color(0xFF001D33),
    secondary = Color(0xFF4F6070),
    secondaryContainer = Color(0xFFD3E4F7),
    onSecondaryContainer = Color(0xFF0C1D2A),
    tertiary = Color(0xFF8A5000),
    tertiaryContainer = Color(0xFFFFDDB8),
    onTertiaryContainer = Color(0xFF2C1700),
    background = Color(0xFFF6F9FD),
    onBackground = Color(0xFF181C20),
    surface = Color(0xFFF6F9FD),
    onSurface = Color(0xFF181C20),
    surfaceVariant = Color(0xFFDEE3EB),
    onSurfaceVariant = Color(0xFF42474E),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F4F9),
    surfaceContainer = Color(0xFFEAEEF3),
    surfaceContainerHigh = Color(0xFFE4E8ED),
    surfaceContainerHighest = Color(0xFFDFE3E8),
    outline = Color(0xFF72777F),
    outlineVariant = Color(0xFFC2C7CF),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9BCBFF),
    onPrimary = Color(0xFF003354),
    primaryContainer = Color(0xFF004B77),
    onPrimaryContainer = Color(0xFFD0E8FF),
    secondary = Color(0xFFB7C8DA),
    secondaryContainer = Color(0xFF384857),
    onSecondaryContainer = Color(0xFFD3E4F7),
    tertiary = Color(0xFFFFB960),
    tertiaryContainer = Color(0xFF693C00),
    onTertiaryContainer = Color(0xFFFFDDB8),
    background = Color(0xFF0E1318),
    onBackground = Color(0xFFDFE3E8),
    surface = Color(0xFF0E1318),
    onSurface = Color(0xFFDFE3E8),
    surfaceVariant = Color(0xFF42474E),
    onSurfaceVariant = Color(0xFFC2C7CF),
    surfaceContainerLowest = Color(0xFF090E13),
    surfaceContainerLow = Color(0xFF161B21),
    surfaceContainer = Color(0xFF1A1F25),
    surfaceContainerHigh = Color(0xFF252A30),
    surfaceContainerHighest = Color(0xFF30353B),
    outline = Color(0xFF8C9199),
    outlineVariant = Color(0xFF42474E),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

/** Skor ve uyarılar için anlamsal renkler (açık/koyu temaya göre). */
@Immutable
data class HavaSemanticColors(
    val good: Color,
    val moderate: Color,
    val poor: Color
)

private val LightSemantic = HavaSemanticColors(
    good = Color(0xFF1B7F3B),
    moderate = Color(0xFFB26A00),
    poor = Color(0xFFC62828)
)

private val DarkSemantic = HavaSemanticColors(
    good = Color(0xFF7FDC95),
    moderate = Color(0xFFFFC266),
    poor = Color(0xFFFF8A80)
)

object HavaTheme {
    val semantic: HavaSemanticColors
        @Composable get() = if (isSystemInDarkTheme()) DarkSemantic else LightSemantic

    /** Ana hava kartının gündüz/gece gradyanı; üzerindeki metin her iki temada da beyazdır. */
    fun heroBrush(isDay: Boolean): Brush = if (isDay) {
        Brush.linearGradient(listOf(Color(0xFF1E88E5), Color(0xFF3949AB)))
    } else {
        Brush.linearGradient(listOf(Color(0xFF1A237E), Color(0xFF311B92)))
    }
}

@Composable
fun HavaAppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
