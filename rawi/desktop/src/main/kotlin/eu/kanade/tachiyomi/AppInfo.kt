package eu.kanade.tachiyomi

import eu.kanade.tachiyomi.source.model.SManga
import io.github.zolexx.rawi.ui.screens.DESKTOP_VERSION

/** Host app facts that extensions may read. Part of the extension API: keep names and types. */
@Suppress("UNUSED")
object AppInfo {
    fun getVersionCode(): Int = 1

    fun getVersionName(): String = DESKTOP_VERSION

    fun getSupportedImageMimeTypes(): List<String> = listOf("image/jpeg", "image/png", "image/webp", "image/gif")

    fun getMaxContentRating(): SManga.ContentRating = SManga.ContentRating.entries.last()
}
