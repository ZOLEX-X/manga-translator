package io.github.zolexx.rawi.translate

object TextCleanup {

    /**
     * Comic lettering is usually all capitals, which translators read as shouting or acronyms
     * and translate worse. Mostly-uppercase text becomes sentence case; other text is left alone.
     */
    fun sentenceCase(text: String): String {
        val letters = text.filter(Char::isLetter)
        if (letters.isEmpty() || letters.count(Char::isUpperCase) < letters.length * 0.7) return text

        val lower = text.lowercase()
        return buildString {
            var startOfSentence = true
            lower.forEachIndexed { i, c ->
                when {
                    c.isLetter() && startOfSentence -> {
                        append(c.uppercaseChar())
                        startOfSentence = false
                    }
                    c == 'i' && isStandaloneWord(lower, i) -> append('I')
                    else -> append(c)
                }
                if (c in ".!?") startOfSentence = true
            }
        }
    }

    private fun isStandaloneWord(text: String, i: Int): Boolean {
        val before = text.getOrNull(i - 1)
        val after = text.getOrNull(i + 1)
        return (before == null || !before.isLetter()) && (after == null || !after.isLetter())
    }
}
