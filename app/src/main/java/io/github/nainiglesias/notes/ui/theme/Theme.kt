package io.github.nainiglesias.notes.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// tokyonight, as the laptop (nvim, sway): night when the phone is dark, day when it is light
private val Night = darkColorScheme(
    primary = Color(0xFF7AA2F7),
    onPrimary = Color(0xFF1A1B26),
    primaryContainer = Color(0xFF3D59A1),
    onPrimaryContainer = Color(0xFFC0CAF5),
    secondary = Color(0xFFBB9AF7),
    onSecondary = Color(0xFF1A1B26),
    tertiary = Color(0xFF9ECE6A),
    background = Color(0xFF1A1B26),
    onBackground = Color(0xFFC0CAF5),
    surface = Color(0xFF1A1B26),
    onSurface = Color(0xFFC0CAF5),
    surfaceVariant = Color(0xFF292E42),
    onSurfaceVariant = Color(0xFFA9B1D6),
    surfaceContainer = Color(0xFF1F2335),
    surfaceContainerHigh = Color(0xFF24283B),
    surfaceContainerHighest = Color(0xFF292E42),
    surfaceContainerLow = Color(0xFF1F2335),
    outline = Color(0xFF565F89),
    outlineVariant = Color(0xFF3B4261),
    error = Color(0xFFF7768E),
    onError = Color(0xFF1A1B26),
)

private val Day = lightColorScheme(
    primary = Color(0xFF2E7DE9),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF9854F1),
    tertiary = Color(0xFF587539),
    background = Color(0xFFE1E2E7),
    onBackground = Color(0xFF3760BF),
    surface = Color(0xFFE1E2E7),
    onSurface = Color(0xFF3760BF),
    surfaceVariant = Color(0xFFC4C8DA),
    onSurfaceVariant = Color(0xFF6172B0),
    surfaceContainer = Color(0xFFD0D5E3),
    outline = Color(0xFF848CB5),
    error = Color(0xFFF52A65),
)

@Composable
fun NotesTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Night else Day, content = content)
}
