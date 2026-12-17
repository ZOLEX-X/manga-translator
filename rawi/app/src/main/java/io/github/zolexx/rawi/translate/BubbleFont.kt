package io.github.zolexx.rawi.translate

import android.graphics.Paint
import android.graphics.Typeface
import io.github.zolexx.rawi.Rawi

/** The lettering used for translated text; fonts are in assets/fonts (SIL Open Font License). */
enum class BubbleFont(val label: String, private val file: String?, private val weight: Int? = null) {
    AUTO("Automatic (Tajawal for Arabic, phone font for others)", null),
    PHONE("Phone font", null),
    TAJAWAL("Tajawal, clean Arabic and Latin", "Tajawal-Bold.ttf"),
    ALMARAI("Almarai, round Arabic and Latin", "Almarai-Bold.ttf"),
    NASKH("Noto Naskh, classic Arabic", "NotoNaskhArabic.ttf", weight = 700),
    COMIC("Comic Neue, comic lettering (Latin)", "ComicNeue-Bold.ttf"),
    BANGERS("Bangers, comic capitals (Latin)", "Bangers-Regular.ttf"),
    ;

    /** Sets the font on [paint]; Arabic-script targets get Tajawal when the choice is automatic. */
    fun applyTo(paint: Paint, rtl: Boolean) {
        val font = if (this == AUTO) (if (rtl) TAJAWAL else PHONE) else this
        paint.typeface = font.typeface()
        // Noto Naskh ships as one variable font; pick its bold weight.
        paint.fontVariationSettings = font.weight?.let { "'wght' $it" }
    }

    private fun typeface(): Typeface = file?.let { name ->
        loaded.getOrPut(name) {
            runCatching { Typeface.createFromAsset(Rawi.app.assets, "fonts/$name") }.getOrDefault(Typeface.DEFAULT_BOLD)
        }
    } ?: Typeface.DEFAULT_BOLD

    private companion object {
        val loaded = java.util.concurrent.ConcurrentHashMap<String, Typeface>()
    }
}
