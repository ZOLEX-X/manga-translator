package io.github.zolexx.rawi.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer

/** Pages stretched less than this much are left as they are. */
private const val MIN_STRETCH = 1.25f

/** An unsharp mask whose reach is [radius] screen pixels: about one pixel of the stretched page. */
private const val SHARPEN_SHADER = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float amount;

// Neighbours past the edge repeat the edge, so page edges get no bright seam.
half4 at(float2 p) {
    return content.eval(clamp(p, float2(0.5), size - float2(0.5)));
}

half4 main(float2 p) {
    half4 c = content.eval(p);
    half4 around = at(p + float2(radius, 0.0)) + at(p - float2(radius, 0.0)) +
        at(p + float2(0.0, radius)) + at(p - float2(0.0, radius));
    half3 sharp = c.rgb + (c.rgb - around.rgb * 0.25) * half(amount);
    return half4(clamp(sharp, 0.0, 1.0), c.a);
}
"""

/**
 * Sharpens an image of [imageWidth] x [imageHeight] pixels when it is drawn larger than it is, as low-quality
 * pages are; [amount] 0 leaves it alone. Runs on the graphics chip, so it costs no battery to speak of.
 * Needs Android 13; older phones show the page as it is.
 */
fun Modifier.sharpen(imageWidth: Int, imageHeight: Int, amount: Float): Modifier =
    if (amount <= 0f || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) this else graphicsLayer {
        val stretch = minOf(size.width / imageWidth, size.height / imageHeight)
        renderEffect = if (stretch >= MIN_STRETCH && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) sharpenEffect(size.width, size.height, stretch, amount) else null
    }

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun sharpenEffect(width: Float, height: Float, radius: Float, amount: Float): RenderEffect {
    val shader = RuntimeShader(SHARPEN_SHADER)
    shader.setFloatUniform("size", width, height)
    shader.setFloatUniform("radius", radius)
    shader.setFloatUniform("amount", amount)
    return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
}
