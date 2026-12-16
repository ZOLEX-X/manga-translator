package io.github.zolexx.rawi.translate

/** Languages a page can be read from. [script] picks the ML Kit OCR model. */
enum class TranslateSource(val code: String, val label: String, val script: OcrScript) {
    AUTO("auto", "Auto (from the source)", OcrScript.LATIN),
    JAPANESE("ja", "日本語 Japanese", OcrScript.JAPANESE),
    KOREAN("ko", "한국어 Korean", OcrScript.KOREAN),
    CHINESE("zh", "中文 Chinese", OcrScript.CHINESE),
    ENGLISH("en", "English", OcrScript.LATIN),
    SPANISH("es", "Español", OcrScript.LATIN),
    FRENCH("fr", "Français", OcrScript.LATIN),
    PORTUGUESE("pt", "Português", OcrScript.LATIN),
    INDONESIAN("id", "Indonesia", OcrScript.LATIN),
    VIETNAMESE("vi", "Tiếng Việt", OcrScript.LATIN),
    TURKISH("tr", "Türkçe", OcrScript.LATIN),
    HINDI("hi", "हिन्दी Hindi", OcrScript.DEVANAGARI),
    ;

    /**
     * [AUTO] becomes the language the manga's source declares, such as "ko" or "pt-BR".
     * Sources for many languages say "all" or "mul", which falls back to English.
     */
    fun resolve(sourceLang: String?): TranslateSource {
        if (this != AUTO) return this
        val code = sourceLang?.substringBefore('-')?.lowercase()
        return entries.firstOrNull { it != AUTO && it.code == code } ?: ENGLISH
    }
}

enum class OcrScript { LATIN, JAPANESE, KOREAN, CHINESE, DEVANAGARI }

enum class TranslateTarget(val code: String, val label: String, val englishName: String, val rtl: Boolean = false) {
    ARABIC("ar", "العربية Arabic", "Arabic", rtl = true),
    ENGLISH("en", "English", "English"),
    FRENCH("fr", "Français", "French"),
    SPANISH("es", "Español", "Spanish"),
    PORTUGUESE("pt", "Português", "Portuguese"),
    GERMAN("de", "Deutsch", "German"),
    TURKISH("tr", "Türkçe", "Turkish"),
    INDONESIAN("id", "Indonesia", "Indonesian"),
    RUSSIAN("ru", "Русский", "Russian"),
    PERSIAN("fa", "فارسی Persian", "Persian", rtl = true),
    URDU("ur", "اردو Urdu", "Urdu", rtl = true),
}
