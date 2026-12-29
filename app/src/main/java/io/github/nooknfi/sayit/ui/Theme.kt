package io.github.nooknfi.sayit.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Blue is always "me", green is always "them".
private val Light = lightColorScheme(
    primary = Color(0xFF1F3BD9), onPrimary = Color.White,
    primaryContainer = Color(0xFFDFE4FF), onPrimaryContainer = Color(0xFF0A1A6B),
    secondary = Color(0xFF0A6E5C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3F0E7), onSecondaryContainer = Color(0xFF00382D),
    background = Color(0xFFF7F8FC), onBackground = Color(0xFF14172B),
    surface = Color(0xFFF7F8FC), onSurface = Color(0xFF14172B),
    surfaceVariant = Color(0xFFE6E8F2), onSurfaceVariant = Color(0xFF4A4F68),
    surfaceContainer = Color(0xFFECEEF7), surfaceContainerLow = Color.White, surfaceContainerHigh = Color(0xFFE6E8F2),
    outline = Color(0xFF7A8099), outlineVariant = Color(0xFFCBCFDF),
    error = Color(0xFFB3261E),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFB4C0FF), onPrimary = Color(0xFF0A1A6B),
    primaryContainer = Color(0xFF2A3A9E), onPrimaryContainer = Color(0xFFDFE4FF),
    secondary = Color(0xFF7FD8C0), onSecondary = Color(0xFF00382D),
    secondaryContainer = Color(0xFF0B5144), onSecondaryContainer = Color(0xFFD3F0E7),
    background = Color(0xFF10121F), onBackground = Color(0xFFE6E8F5),
    surface = Color(0xFF10121F), onSurface = Color(0xFFE6E8F5),
    surfaceVariant = Color(0xFF2C3047), onSurfaceVariant = Color(0xFFBFC4DA),
    surfaceContainer = Color(0xFF1A1D2E), surfaceContainerLow = Color(0xFF171A2A), surfaceContainerHigh = Color(0xFF252940),
    outline = Color(0xFF8A90AB), outlineVariant = Color(0xFF3B405A),
)

@Composable
fun SayItTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
