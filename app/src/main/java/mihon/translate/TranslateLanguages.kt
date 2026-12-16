package mihon.translate

/** Languages a page can be read from. [script] picks the ML Kit OCR model. */
enum class TranslateSource(val code: String, val label: String, val script: OcrScript) {
    JAPANESE("ja", "日本語", OcrScript.JAPANESE),
    KOREAN("ko", "한국어", OcrScript.KOREAN),
    CHINESE("zh", "中文", OcrScript.CHINESE),
    ENGLISH("en", "English", OcrScript.LATIN),
    SPANISH("es", "Español", OcrScript.LATIN),
    FRENCH("fr", "Français", OcrScript.LATIN),
    INDONESIAN("id", "Indonesia", OcrScript.LATIN),
    HINDI("hi", "हिन्दी", OcrScript.DEVANAGARI),
}

enum class OcrScript { LATIN, JAPANESE, KOREAN, CHINESE, DEVANAGARI }

enum class TranslateTarget(val code: String, val label: String, val englishName: String, val rtl: Boolean) {
    ARABIC("ar", "العربية", "Arabic", true),
    ENGLISH("en", "English", "English", false),
}
