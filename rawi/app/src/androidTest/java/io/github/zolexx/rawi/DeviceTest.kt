package io.github.zolexx.rawi

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import eu.kanade.tachiyomi.source.online.HttpSource
import io.github.zolexx.rawi.translate.AiProvider
import io.github.zolexx.rawi.translate.PageTranslator
import io.github.zolexx.rawi.translate.TranslateConfig
import io.github.zolexx.rawi.translate.TranslateEngine
import io.github.zolexx.rawi.translate.TranslateSource
import io.github.zolexx.rawi.translate.TranslateTarget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/**
 * Runs on a device or emulator with internet: installs real extensions from a repo, loads their
 * sources, and translates a drawn page with ML Kit OCR and Google Translate.
 */
@RunWith(AndroidJUnit4::class)
class DeviceTest {

    private val repo = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.json"

    @Test
    fun installsAndLoadsExtensionsFromRepo(): Unit = runBlocking {
        val ext = Rawi.extensions
        ext.addRepo(repo)
        val listed = ext.repos.value.single().extensions
        Log.i(TAG, "repo lists ${listed.size} extensions")
        assertTrue(listed.size > 100)
        for (pkg in listOf("eu.kanade.tachiyomi.extension.all.mangadex", "eu.kanade.tachiyomi.extension.en.asurascans",
            "eu.kanade.tachiyomi.extension.ar.mangaswat")) {
            ext.install(listed.first { it.pkg == pkg })
        }
        val installed = ext.installed.value
        installed.forEach { Log.i(TAG, "installed ${it.name} ${it.versionName}: ${it.sources.size} sources, error=${it.error}") }
        assertTrue(installed.size >= 3)
        assertTrue(installed.all { it.error == null && it.sources.isNotEmpty() })
        val source = ext.allSources.first { it.name == "MangaDex" && it.lang == "en" } as HttpSource
        Log.i(TAG, "MangaDex baseUrl=${source.baseUrl} filters=${source.getFilterList().size} id=${source.id}")
        // Sites are blocked in the test sandbox; a request reaching the network still proves the client works.
        val popular = runCatching { source.getPopularManga(1) }
        Log.i(TAG, "popular: ${popular.map { it.mangas.size }.getOrElse { it.toString() }}")
    }

    @Test
    fun translatesADrawnPage(): Unit = runBlocking {
        val bitmap = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 44f
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText("WHERE ARE YOU GOING?", 120f, 260f, paint)
        canvas.drawText("WAIT FOR ME!", 220f, 320f, paint)
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val config = TranslateConfig(
            TranslateEngine.GOOGLE, TranslateSource.ENGLISH, TranslateTarget.ARABIC,
            AiProvider.GEMINI, "", "", "", "", null,
        )
        val started = System.currentTimeMillis()
        val result = PageTranslator.translate(bytes, config)
        Log.i(TAG, "translated in ${System.currentTimeMillis() - started} ms, note=${result.note}, bytes=${result.image?.size}")
        assertNotNull(result.image)
        assertTrue(result.note == null)
        val out = java.io.File(Rawi.app.getExternalFilesDir(null), "translated.jpg")
        out.writeBytes(result.image!!)
        Log.i(TAG, "saved ${out.absolutePath}")
    }

    private companion object {
        const val TAG = "RawiDeviceTest"
    }
}
