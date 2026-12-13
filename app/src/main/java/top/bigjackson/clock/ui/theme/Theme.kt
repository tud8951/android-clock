package top.bigjackson.clock.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ClockColorScheme = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    secondary = Color(0xFFB3B3B3),
    onSecondary = Color.Black,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF121212),
    onSurfaceVariant = Color(0xFF9E9E9E)
)

@Composable
fun ClockTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ClockColorScheme,
        typography = Typography,
        content = content
    )
}