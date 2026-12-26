package io.github.zolexx.rawi.data

import java.text.Normalizer

/**
 * A title reduced to what tells series apart, so the same series from two sources matches:
 * lower case, no accents, no bracketed notes like "(Official)", punctuation as spaces.
 */
fun normalizeTitle(title: String): String {
    fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase()
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
    val withoutNotes = plain(title.replace(Regex("[(\\[{【（][^)\\]}】）]*[)\\]}】）]"), " "))
    return withoutNotes.ifEmpty { plain(title) }
}

/** Items with the same [normalizeTitle], each group in the order first found. */
fun <T> groupByTitle(items: List<T>, title: (T) -> String): List<List<T>> =
    items.groupBy { normalizeTitle(title(it)) }.values.toList()

/** How well [title] fits a search for [query]: 0 the same, 1 starts with it, 2 has every word, 3 otherwise. */
fun titleMatch(title: String, query: String): Int {
    val t = normalizeTitle(title)
    val q = normalizeTitle(query)
    return when {
        q.isEmpty() -> 3
        t == q -> 0
        t.startsWith(q) -> 1
        q.split(' ').all { it in t } -> 2
        else -> 3
    }
}

/**
 * Whether two titles look like the same series: the same once cleaned up, or one is the other
 * plus more words ("Solo Leveling" and "Solo Leveling: Ragnarok"), to ask before saving it twice.
 */
fun similarTitles(a: String, b: String): Boolean {
    val x = normalizeTitle(a)
    val y = normalizeTitle(b)
    if (x.isEmpty() || y.isEmpty()) return false
    if (x == y) return true
    val (short, long) = if (x.length <= y.length) x to y else y to x
    return short.length >= 4 && long.startsWith("$short ")
}
