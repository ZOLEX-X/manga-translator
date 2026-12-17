package io.github.zolexx.rawi.translate

import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontVariation
import org.jetbrains.skia.paragraph.FontCollection
import org.jetbrains.skia.paragraph.TypefaceFontProvider

/** The lettering used for translated text; fonts are in assets/fonts (SIL Open Font License). */
enum class BubbleFont(val label: String, private val file: String?, private val weight: Int? = null) {
    AUTO("Automatic (Tajawal for Arabic, system font for others)", null),
    PHONE("System font", null),
    TAJAWAL("Tajawal, clean Arabic and Latin", "Tajawal-Bold.ttf"),
    ALMARAI("Almarai, round Arabic and Latin", "Almarai-Bold.ttf"),
    NASKH("Noto Naskh, classic Arabic", "NotoNaskhArabic.ttf", weight = 700),
    COMIC("Comic Neue, comic lettering (Latin)", "ComicNeue-Bold.ttf"),
    BANGERS("Bangers, comic capitals (Latin)", "Bangers-Regular.ttf"),
    ;

    /** Font families to ask for, best first; Tajawal comes last so Arabic always has a font. */
    fun families(rtl: Boolean): Array<String> {
        val font = if (this == AUTO) (if (rtl) TAJAWAL else PHONE) else this
        val first = if (font.file != null) arrayOf(font.family) else SYSTEM
        return first + TAJAWAL.family
    }

    private val family get() = "Rawi $name"

    companion object {
        private val SYSTEM = arrayOf("Segoe UI", "Arial", "Noto Sans", "DejaVu Sans")

        /** The bundled fonts plus the system's, for Skia's paragraph layout. */
        val collection: FontCollection by lazy {
            val provider = TypefaceFontProvider()
            for (font in entries) {
                val bytes = font.file?.let { BubbleFont::class.java.getResourceAsStream("/fonts/$it")?.use { s -> s.readBytes() } } ?: continue
                var typeface = FontMgr.default.makeFromData(Data.makeFromBytes(bytes)) ?: continue
                // Noto Naskh ships as one variable font; pick its bold weight.
                font.weight?.let { typeface = typeface.makeClone(FontVariation("wght", it.toFloat())) }
                provider.registerTypeface(typeface, font.family)
            }
            FontCollection().setAssetFontManager(provider).setDefaultFontManager(FontMgr.default)
        }
    }
}
