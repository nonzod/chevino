package app.chevino.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Bordeaux = Color(0xFF6E1A2B)
private val BordeauxLight = Color(0xFFFFB2BC)
private val Cream = Color(0xFFF6E9D8)

private val LightColors = lightColorScheme(
    primary = Bordeaux,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD9DD),
    onPrimaryContainer = Color(0xFF3F0010),
    secondary = Color(0xFF75565A),
    tertiary = Color(0xFF7A5900),
    background = Color(0xFFFFF8F6),
    surface = Color(0xFFFFF8F6),
)

private val DarkColors = darkColorScheme(
    primary = BordeauxLight,
    onPrimary = Color(0xFF5E1124),
    primaryContainer = Color(0xFF7C2939),
    onPrimaryContainer = Cream,
    secondary = Color(0xFFE5BDC1),
    tertiary = Color(0xFFF0C048),
)

@Composable
fun ChevinoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}
