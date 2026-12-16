package mihon.translate

/** Languages a page can be read from. [script] picks the ML Kit OCR model. */
enum class TranslateSource(val code: String, val label: String, val script: OcrScript) {
    AUTO("auto", "Auto (from source)", OcrScript.LATIN),
    JAPANESE("ja", "日本語", OcrScript.JAPANESE),
    KOREAN("ko", "한국어", OcrScript.KOREAN),
    CHINESE("zh", "中文", OcrScript.CHINESE),
    ENGLISH("en", "English", OcrScript.LATIN),
    SPANISH("es", "Español", OcrScript.LATIN),
    FRENCH("fr", "Français", OcrScript.LATIN),
    INDONESIAN("id", "Indonesia", OcrScript.LATIN),
    HINDI("hi", "हिन्दी", OcrScript.DEVANAGARI),
    ;

    /**
     * [AUTO] becomes the language the manga's source (extension) declares, such as "ko" or
     * "pt-BR". Sources for many languages say "all" or "other", which falls back to English.
     */
    fun resolve(sourceLang: String?): TranslateSource {
        if (this != AUTO) return this
        val code = sourceLang?.substringBefore('-')?.lowercase()
        return entries.firstOrNull { it != AUTO && it.code == code } ?: ENGLISH
    }
}

enum class OcrScript { LATIN, JAPANESE, KOREAN, CHINESE, DEVANAGARI }

enum class TranslateTarget(val code: String, val label: String, val englishName: String, val rtl: Boolean) {
    ARABIC("ar", "العربية", "Arabic", true),
    ENGLISH("en", "English", "English", false),
}
