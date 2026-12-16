package eu.kanade.tachiyomi

import eu.kanade.tachiyomi.source.model.SManga
import io.github.zolexx.rawi.BuildConfig

/** Host app facts that extensions may read. Part of the extension API: keep names and types. */
@Suppress("UNUSED")
object AppInfo {
    fun getVersionCode(): Int = BuildConfig.VERSION_CODE

    fun getVersionName(): String = BuildConfig.VERSION_NAME

    fun getSupportedImageMimeTypes(): List<String> =
        listOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/heif", "image/avif")

    fun getMaxContentRating(): SManga.ContentRating = SManga.ContentRating.entries.last()
}
