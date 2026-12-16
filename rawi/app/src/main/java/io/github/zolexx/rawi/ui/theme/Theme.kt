package io.github.zolexx.rawi.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.ThemeMode

/**
 * Rawi's color themes. Each is a hue for the main color, a second hue for accents and how
 * colorful it is; light and dark schemes are built from them.
 */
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
    DYNAMIC("Wallpaper colors", 262f, 320f, 0.62f),
}

private fun tone(hue: Float, saturation: Float, lightness: Float) =
    Color(ColorUtils.HSLToColor(floatArrayOf(hue, saturation, lightness)))

fun Palette.scheme(dark: Boolean, pureBlack: Boolean): ColorScheme {
    val h = hue
    val a = accentHue
    val s = saturation
    val n = (s * 0.18f).coerceAtMost(0.12f) // neutral surfaces carry a hint of the hue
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
    val mode by Rawi.settings.themeMode.state.collectAsStateWithLifecycle()
    return when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
}

@Composable
fun RawiTheme(content: @Composable () -> Unit) {
    val palette by Rawi.settings.palette.state.collectAsStateWithLifecycle()
    val pureBlack by Rawi.settings.pureBlack.state.collectAsStateWithLifecycle()
    val dark = isDark()
    val context = LocalContext.current
    val scheme = if (palette == Palette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val base = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (dark && pureBlack) base.copy(background = Color.Black, surface = Color.Black) else base
    } else {
        palette.scheme(dark, pureBlack)
    }
    val textSize by Rawi.settings.textSize.state.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * textSize.scale)) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
