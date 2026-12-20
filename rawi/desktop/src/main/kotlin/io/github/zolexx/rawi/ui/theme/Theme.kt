package io.github.zolexx.rawi.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.ThemeMode

/** The same color themes as the Android app (minus wallpaper colors, which Windows doesn't offer). */
enum class Palette(val label: String, val hue: Float, val accentHue: Float, val saturation: Float) {
    RAWI("Rawi Ink", 262f, 320f, 0.62f),
    SAKURA("Sakura", 338f, 20f, 0.6f),
    OCEAN("Ocean", 205f, 175f, 0.65f),
    FOREST("Forest", 140f, 85f, 0.45f),
    SUNSET("Sunset", 24f, 345f, 0.75f),
    CRIMSON("Crimson", 355f, 30f, 0.65f),
    LAVENDER("Lavender", 280f, 240f, 0.45f),
    MINT("Mint", 165f, 195f, 0.5f),
    GOLD("Sand & Gold", 42f, 20f, 0.6f),
    MOCHA("Mocha", 25f, 40f, 0.3f),
    NIGHT_SKY("Night Sky", 228f, 265f, 0.55f),
    MONO("Monochrome", 0f, 0f, 0f),
}

/** HSL to a color, the same formula as Android's ColorUtils.HSLToColor. */
private fun tone(hue: Float, saturation: Float, lightness: Float): Color {
    val s = saturation.coerceIn(0f, 1f)
    val l = lightness.coerceIn(0f, 1f)
    val c = (1f - kotlin.math.abs(2 * l - 1f)) * s
    val m = l - 0.5f * c
    val x = c * (1f - kotlin.math.abs((hue / 60f % 2f) - 1f))
    val (r, g, b) = when ((hue.toInt() / 60) % 6) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color((r + m).coerceIn(0f, 1f), (g + m).coerceIn(0f, 1f), (b + m).coerceIn(0f, 1f))
}

fun Palette.scheme(dark: Boolean, pureBlack: Boolean): ColorScheme {
    val h = hue
    val a = accentHue
    val s = saturation
    val n = (s * 0.18f).coerceAtMost(0.12f)
    return if (dark) {
        val bg = if (pureBlack) Color.Black else tone(h, n, 0.07f)
        darkColorScheme(
            primary = tone(h, s, 0.76f),
            onPrimary = tone(h, s, 0.18f),
            primaryContainer = tone(h, s * 0.8f, 0.28f),
            onPrimaryContainer = tone(h, s, 0.9f),
            secondary = tone(h, s * 0.35f, 0.75f),
            onSecondary = tone(h, s * 0.35f, 0.18f),
            secondaryContainer = tone(h, s * 0.3f, 0.25f),
            onSecondaryContainer = tone(h, s * 0.3f, 0.9f),
            tertiary = tone(a, s, 0.76f),
            onTertiary = tone(a, s, 0.18f),
            tertiaryContainer = tone(a, s * 0.8f, 0.28f),
            onTertiaryContainer = tone(a, s, 0.9f),
            background = bg,
            onBackground = tone(h, n, 0.9f),
            surface = bg,
            onSurface = tone(h, n, 0.9f),
            surfaceVariant = tone(h, n * 1.5f, 0.22f),
            onSurfaceVariant = tone(h, n * 1.5f, 0.78f),
            surfaceContainerLowest = if (pureBlack) Color.Black else tone(h, n, 0.05f),
            surfaceContainerLow = if (pureBlack) tone(h, n, 0.05f) else tone(h, n, 0.09f),
            surfaceContainer = if (pureBlack) tone(h, n, 0.07f) else tone(h, n, 0.11f),
            surfaceContainerHigh = if (pureBlack) tone(h, n, 0.1f) else tone(h, n, 0.14f),
            surfaceContainerHighest = if (pureBlack) tone(h, n, 0.13f) else tone(h, n, 0.18f),
            outline = tone(h, n, 0.55f),
            outlineVariant = tone(h, n, 0.3f),
        )
    } else {
        lightColorScheme(
            primary = tone(h, s, 0.4f),
            onPrimary = Color.White,
            primaryContainer = tone(h, s, 0.9f),
            onPrimaryContainer = tone(h, s, 0.15f),
            secondary = tone(h, s * 0.35f, 0.4f),
            onSecondary = Color.White,
            secondaryContainer = tone(h, s * 0.4f, 0.88f),
            onSecondaryContainer = tone(h, s * 0.35f, 0.15f),
            tertiary = tone(a, s, 0.4f),
            onTertiary = Color.White,
            tertiaryContainer = tone(a, s, 0.9f),
            onTertiaryContainer = tone(a, s, 0.15f),
            background = tone(h, n * 2, 0.985f),
            onBackground = tone(h, n, 0.1f),
            surface = tone(h, n * 2, 0.985f),
            onSurface = tone(h, n, 0.1f),
            surfaceVariant = tone(h, n * 2, 0.9f),
            onSurfaceVariant = tone(h, n * 2, 0.3f),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = tone(h, n * 2, 0.965f),
            surfaceContainer = tone(h, n * 2, 0.945f),
            surfaceContainerHigh = tone(h, n * 2, 0.925f),
            surfaceContainerHighest = tone(h, n * 2, 0.9f),
            outline = tone(h, n, 0.5f),
            outlineVariant = tone(h, n, 0.8f),
        )
    }
}

@Composable
fun isDark(): Boolean {
    val mode by Rawi.settings.themeMode.state.collectAsState()
    return when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
}

@Composable
fun RawiTheme(content: @Composable () -> Unit) {
    val palette by Rawi.settings.palette.state.collectAsState()
    val pureBlack by Rawi.settings.pureBlack.state.collectAsState()
    val textSize by Rawi.settings.textSize.state.collectAsState()
    val uiScale by Rawi.settings.uiScale.state.collectAsState()
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density * uiScale, density.fontScale * textSize.scale)) {
        MaterialTheme(colorScheme = palette.scheme(isDark(), pureBlack), content = content)
    }
}
