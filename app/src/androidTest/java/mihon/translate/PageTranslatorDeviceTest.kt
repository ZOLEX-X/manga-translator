package mihon.translate

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Runs the whole pipeline on a real English webtoon page and saves the result for a look. */
@RunWith(AndroidJUnit4::class)
class PageTranslatorDeviceTest {

    @Test
    fun translatesEnglishPageToArabic() {
        runBlocking { translatePage(TranslateTarget.ARABIC, "translated_ar.jpg") }
    }

    /** Needs no model download, so it checks OCR, grouping and drawing offline. */
    @Test
    fun redrawsEnglishPageInEnglish() {
        runBlocking { translatePage(TranslateTarget.ENGLISH, "translated_en.jpg") }
    }

    private suspend fun translatePage(target: TranslateTarget, outName: String) {
        val testContext = InstrumentationRegistry.getInstrumentation().context
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val page = Buffer().readFrom(testContext.assets.open("english_page.jpg"))

        val result = PageTranslator.translate(appContext, page, TranslateSource.JAPANESE, target).page

        assertNotNull("No text was found on the page", result)
        File(appContext.getExternalFilesDir(null), outName).outputStream().use { result!!.writeTo(it) }
    }
}
