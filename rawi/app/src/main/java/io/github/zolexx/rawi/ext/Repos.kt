package io.github.zolexx.rawi.ext

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient

/** One extension as an extension repo lists it. */
data class RepoExtension(
    val name: String,
    val pkg: String,
    val versionCode: Long,
    val versionName: String,
    val lib: String,
    val lang: String,
    val nsfw: Boolean,
    val apkUrl: String,
    val iconUrl: String?,
    val repoUrl: String,
    val signingKey: String?,
)

data class Repo(val url: String, val name: String, val signingKey: String?, val extensions: List<RepoExtension>)

/**
 * Reads extension repos in both formats in use: the current one (index.json with an
 * "extensionList", next to index.pb) and the older index.min.json list with repo.json.
 */
object Repos {

    /** The folder a pasted repo link points to, whichever index file the link names. */
    fun baseUrl(input: String): String {
        val url = input.trim().removeSuffix("/")
        val last = url.substringAfterLast('/')
        return if (last.startsWith("index.") || last == "repo.json") url.substringBeforeLast('/') else url
    }

    suspend fun fetch(client: OkHttpClient, input: String): Repo {
        val base = baseUrl(input)
        val current = runCatching { getJson(client, "$base/index.json") }.getOrNull()
        if (current is JsonObject && "extensionList" in current) return parseCurrent(base, current)
        val list = getJson(client, "$base/index.min.json").jsonArray
        val meta = runCatching { getJson(client, "$base/repo.json").jsonObject["meta"]?.jsonObject }.getOrNull()
        return parseLegacy(base, list, meta)
    }

    private suspend fun getJson(client: OkHttpClient, url: String): JsonElement =
        client.newCall(GET(url)).awaitSuccess().use { Json.parseToJsonElement(it.body.string()) }

    internal fun parseCurrent(base: String, root: JsonObject): Repo {
        val key = root.str("signingKey")
        val exts = root["extensionList"]!!.jsonObject["extensions"]!!.jsonArray.mapNotNull { e ->
            val o = e.jsonObject
            val res = o["resources"]?.jsonObject ?: return@mapNotNull null
            val sources = o["sources"]?.jsonArray.orEmpty().map { it.jsonObject.str("language").orEmpty() }.distinct()
            RepoExtension(
                name = o.str("name") ?: return@mapNotNull null,
                pkg = o.str("packageName") ?: return@mapNotNull null,
                versionCode = o["versionCode"]?.jsonPrimitive?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() } ?: 0,
                versionName = o.str("versionName").orEmpty(),
                lib = o.str("extensionLib").orEmpty(),
                lang = sources.singleOrNull() ?: "all",
                nsfw = o.str("contentWarning").let { it != null && it != "CONTENT_WARNING_NONE" && it != "CONTENT_WARNING_SAFE" },
                apkUrl = res.str("apkUrl") ?: return@mapNotNull null,
                iconUrl = res.str("iconUrl"),
                repoUrl = base,
                signingKey = key,
            )
        }
        return Repo(base, root.str("name") ?: base, key, exts)
    }

    internal fun parseLegacy(base: String, list: JsonArray, meta: JsonObject?): Repo {
        val key = meta?.str("signingKeyFingerprint")
        val exts = list.mapNotNull { e ->
            val o = e.jsonObject
            val pkg = o.str("pkg") ?: return@mapNotNull null
            val version = o.str("version").orEmpty()
            RepoExtension(
                name = o.str("name").orEmpty().removePrefix("Tachiyomi: "),
                pkg = pkg,
                versionCode = o["code"]?.jsonPrimitive?.longOrNull ?: 0,
                versionName = version,
                lib = version.substringBeforeLast('.'),
                lang = o.str("lang") ?: "all",
                nsfw = o["nsfw"]?.jsonPrimitive?.intOrNull == 1,
                apkUrl = "$base/apk/${o.str("apk")}",
                iconUrl = "$base/icon/$pkg.png",
                repoUrl = base,
                signingKey = key,
            )
        }
        return Repo(base, meta?.str("name") ?: base, key, exts)
    }

    private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.contentOrNull
}

/** Which sources Browse lists, when 18+ and mixed sources are on. */
enum class SourceKind(val label: String) {
    ALL("All"),
    REGULAR("Regular"),
    MIXED("Mixed"),
    ADULT("18+"),
    ;

    /** Whether a source or extension with this 18+ mark and name is listed. */
    fun shows(nsfw: Boolean, name: String) = this == ALL || contentKind(nsfw, name) == this

    companion object {
        // shortcut: repos only mark "18+ or mixed" as one flag, so a name like Hentai or Porn counts as 18+ only and
        // the rest as mixed; use the repo's own split if repos ever give one.
        private val adultName = Regex("hentai|porn|xxx|nsfw|18|doujin|sex|erotic|lewd|rule ?34|hitomi|luscious|tsumino|pururin", RegexOption.IGNORE_CASE)

        fun contentKind(nsfw: Boolean, name: String): SourceKind = when {
            !nsfw -> REGULAR
            adultName.containsMatchIn(name) -> ADULT
            else -> MIXED
        }
    }
}
