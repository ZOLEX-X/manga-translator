package io.github.zolexx.rawi.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.model.SChapter
import io.github.zolexx.rawi.Rawi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.SecureRandom

/** A series on a tracking site, as found by search or linked to a series in Rawi. */
@Serializable
data class TrackLink(val remoteId: Long, val title: String, val progress: Int = 0, val total: Int? = null, val cover: String? = null)

enum class TrackService(val label: String) { ANILIST("AniList"), MAL("MyAnimeList") }

/**
 * Sends reading progress to AniList and MyAnimeList. Each service needs a client ID from an
 * app registered on that site (Settings > Tracking); the sign-in comes back to rawi://<service>-auth.
 */
object Tracking {
    private const val ANILIST_API = "https://graphql.anilist.co"
    private const val MAL_API = "https://api.myanimelist.net/v2"
    private val jsonType = "application/json".toMediaType()

    private val client get() = Rawi.network.client
    private val s get() = Rawi.settings

    fun connected(service: TrackService): Boolean = token(service).isNotBlank()

    private fun token(service: TrackService) = when (service) {
        TrackService.ANILIST -> s.anilistToken.get()
        TrackService.MAL -> s.malToken.get()
    }

    /** Opens the site's sign-in page in the browser. */
    fun signIn(context: Context, service: TrackService) {
        val url = when (service) {
            TrackService.ANILIST ->
                "https://anilist.co/api/v2/oauth/authorize?client_id=${s.anilistClientId.get().trim()}&response_type=token"
            TrackService.MAL -> {
                // MyAnimeList uses PKCE with the "plain" method: the challenge is the verifier itself.
                val verifier = randomVerifier()
                s.malVerifier.set(verifier)
                "https://myanimelist.net/v1/oauth2/authorize?response_type=code&client_id=${s.malClientId.get().trim()}" +
                    "&code_challenge=$verifier&code_challenge_method=plain&redirect_uri=${Uri.encode(MAL_REDIRECT)}"
            }
        }
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Finishes a sign-in from the redirect; returns the service, or null if [uri] isn't a sign-in. */
    suspend fun handleRedirect(uri: Uri): TrackService? {
        if (uri.scheme != "rawi") return null
        return when (uri.host) {
            "anilist-auth" -> {
                // AniList puts the token in the fragment: #access_token=...&token_type=Bearer&expires_in=...
                val token = Uri.parse("rawi://x?" + uri.fragment.orEmpty()).getQueryParameter("access_token") ?: return null
                s.anilistToken.set(token)
                s.anilistUserId.set(anilistViewerId().toString())
                TrackService.ANILIST
            }
            "myanimelist-auth" -> {
                val code = uri.getQueryParameter("code") ?: return null
                val body = FormBody.Builder()
                    .add("client_id", s.malClientId.get().trim())
                    .add("grant_type", "authorization_code")
                    .add("code", code)
                    .add("code_verifier", s.malVerifier.get())
                    .add("redirect_uri", MAL_REDIRECT)
                    .build()
                val json = call(Request.Builder().url("https://myanimelist.net/v1/oauth2/token").post(body).build())
                s.malToken.set(json.jsonObject["access_token"]!!.jsonPrimitive.content)
                TrackService.MAL
            }
            else -> null
        }
    }

    fun signOut(service: TrackService) = when (service) {
        TrackService.ANILIST -> s.anilistToken.set("")
        TrackService.MAL -> s.malToken.set("")
    }

    suspend fun search(service: TrackService, query: String): List<TrackLink> = when (service) {
        TrackService.ANILIST -> {
            val data = anilist(
                "query (\$q: String) { Page(perPage: 15) { media(search: \$q, type: MANGA) " +
                    "{ id title { userPreferred } chapters coverImage { medium } } } }",
                buildJsonObject { put("q", query) },
            )
            data.jsonObject["Page"]!!.jsonObject["media"]!!.jsonArray.map { m ->
                val o = m.jsonObject
                TrackLink(
                    remoteId = o["id"]!!.jsonPrimitive.long,
                    title = o["title"]!!.jsonObject["userPreferred"]!!.jsonPrimitive.content,
                    total = o["chapters"]?.jsonPrimitive?.intOrNull,
                    cover = o["coverImage"]?.jsonObject?.get("medium")?.jsonPrimitive?.content,
                )
            }
        }
        TrackService.MAL -> {
            val json = call(mal("$MAL_API/manga?q=${Uri.encode(query.take(64))}&limit=15&fields=num_chapters").get().build())
            json.jsonObject["data"]!!.jsonArray.map { item ->
                val node = item.jsonObject["node"]!!.jsonObject
                TrackLink(
                    remoteId = node["id"]!!.jsonPrimitive.long,
                    title = node["title"]!!.jsonPrimitive.content,
                    total = node["num_chapters"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
                    cover = node["main_picture"]?.jsonObject?.get("medium")?.jsonPrimitive?.content,
                )
            }
        }
    }

    /** Links [manga] to [link] and sends how far the user has read. */
    suspend fun link(manga: MangaRef, service: TrackService, link: TrackLink, chaptersRead: Int) {
        Rawi.library.setTrack(manga, service, link.copy(progress = 0))
        update(manga, service, chaptersRead)
    }

    /** Sends [chapter] as read to every site [manga] is linked to, if it's further than before. */
    suspend fun chapterRead(manga: MangaRef, chapter: SChapter) {
        val number = chapterNumber(chapter) ?: return
        for (service in TrackService.entries) {
            val link = Rawi.library.tracks(manga)[service.name] ?: continue
            if (connected(service) && number > link.progress) runCatching { update(manga, service, number) }
        }
    }

    private suspend fun update(manga: MangaRef, service: TrackService, progress: Int) {
        val link = Rawi.library.tracks(manga)[service.name] ?: return
        // Never lower what the site already has, e.g. from reading in another app.
        val remote = remoteProgress(service, link.remoteId)
        if (progress <= remote) {
            if (remote != link.progress) Rawi.library.setTrack(manga, service, link.copy(progress = remote))
            return
        }
        val done = link.total != null && progress >= link.total
        when (service) {
            TrackService.ANILIST -> anilist(
                "mutation (\$id: Int, \$p: Int, \$s: MediaListStatus) { SaveMediaListEntry(mediaId: \$id, progress: \$p, status: \$s) { id } }",
                buildJsonObject {
                    put("id", link.remoteId)
                    put("p", progress)
                    put("s", if (done) "COMPLETED" else "CURRENT")
                },
            )
            TrackService.MAL -> call(
                mal("$MAL_API/manga/${link.remoteId}/my_list_status").patch(
                    FormBody.Builder()
                        .add("num_chapters_read", progress.toString())
                        .add("status", if (done) "completed" else "reading")
                        .build(),
                ).build(),
            )
        }
        Rawi.library.setTrack(manga, service, link.copy(progress = progress))
    }

    /** Chapters read on the site so far; 0 when the series isn't in the user's list there. */
    private suspend fun remoteProgress(service: TrackService, remoteId: Long): Int = when (service) {
        TrackService.ANILIST -> anilist(
            "query (\$id: Int) { Media(id: \$id) { mediaListEntry { progress } } }",
            buildJsonObject { put("id", remoteId) },
        ).jsonObject["Media"]?.jsonObject?.get("mediaListEntry")
            ?.let { (it as? JsonObject)?.get("progress")?.jsonPrimitive?.intOrNull } ?: 0
        TrackService.MAL -> call(mal("$MAL_API/manga/$remoteId?fields=my_list_status").get().build())
            .jsonObject["my_list_status"]?.jsonObject?.get("num_chapters_read")?.jsonPrimitive?.intOrNull ?: 0
    }

    /** The chapter's number from the source, or from its name ("Chapter 12.5" gives 12). */
    fun chapterNumber(chapter: SChapter): Int? =
        chapter.chapter_number.takeIf { it >= 0 }?.toInt()
            ?: Regex("""(?i)(?:ch(?:apter)?\.?|ep(?:isode)?\.?|#|الفصل)\s*(\d+)""").find(chapter.name)?.groupValues?.get(1)?.toIntOrNull()

    private suspend fun anilistViewerId(): Long =
        anilist("query { Viewer { id } }", buildJsonObject {}).jsonObject["Viewer"]!!.jsonObject["id"]!!.jsonPrimitive.long

    private suspend fun anilist(query: String, variables: JsonObject): JsonElement {
        val body = buildJsonObject {
            put("query", query)
            put("variables", variables)
        }.toString().toRequestBody(jsonType)
        val request = Request.Builder().url(ANILIST_API).post(body)
            .header("Authorization", "Bearer ${s.anilistToken.get()}")
            .header("Accept", "application/json")
            .build()
        return call(request).jsonObject["data"]!!
    }

    private fun mal(url: String) = Request.Builder().url(url).header("Authorization", "Bearer ${s.malToken.get()}")

    private suspend fun call(request: Request): JsonElement =
        client.newCall(request).awaitSuccess().use { Rawi.json.parseToJsonElement(it.body.string()) }

    private fun randomVerifier(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
        val random = SecureRandom()
        return String(CharArray(64) { chars[random.nextInt(chars.length)] })
    }

    const val MAL_REDIRECT = "rawi://myanimelist-auth"
}
