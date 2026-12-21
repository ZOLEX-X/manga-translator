package io.github.zolexx.rawi

import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.ConfigurableSource
import io.github.zolexx.rawi.ui.sourcePreferenceScreen
import eu.kanade.tachiyomi.source.online.HttpSource
import io.github.zolexx.rawi.ext.ApkFile
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

/**
 * Converts real extension APKs and loads their sources, the way an install does. Needs APKs in the
 * folder named by RAWI_TEST_APKS; skipped without them.
 */
class ExtensionLoadTest {
    @Test
    fun `extensions convert and load`() {
        val dir = System.getenv("RAWI_TEST_APKS")?.let(::File)
        assumeTrue(dir != null && dir.isDirectory)
        // RAWI_TEST_DATA keeps the installed extensions, to try them in the app afterwards.
        val data = System.getenv("RAWI_TEST_DATA") ?: Files.createTempDirectory("rawi-test").toString()
        System.setProperty("rawi.data", data)
        Rawi.init()
        val report = dir!!.listFiles { f -> f.name.endsWith(".apk") }!!.sorted().map { apk ->
            runCatching {
                runBlocking { Rawi.extensions.installApk(apk) }
                val pkg = ApkFile.read(apk).packageName
                val ext = Rawi.extensions.installed.value.first { it.pkg == pkg }
                check(ext.error == null) { ext.error!! }
                val first = ext.sources.first()
                (first as? CatalogueSource)?.getFilterList()
                // The source settings screen builds from what the extension adds to it.
                val settings = ext.sources.filterIsInstance<ConfigurableSource>().sumOf { sourcePreferenceScreen(Rawi.app, it).preferenceCount }
                val popular = runCatching { runBlocking { (first as? HttpSource)?.getPopularManga(1) } }
                "OK ${apk.name}: ${ext.sources.size} source(s), ${first.name} (${first.lang}), $settings setting(s) " +
                    "popular -> ${popular.fold({ "${it?.mangas?.size} manga" }, { e -> var r: Throwable = e; while (r.cause != null) r = r.cause!!; r.javaClass.simpleName + ": " + r.message?.take(120) + " @ " + r.stackTrace.take(3).joinToString(" < ") })}"
            }.getOrElse { e ->
                var root: Throwable = e
                while (root.cause != null) root = root.cause!!
                "FAIL ${apk.name}: ${root.javaClass.name}: ${root.message?.take(300)}\n    " +
                    root.stackTrace.take(6).joinToString("\n    ")
            }
        }
        report.forEach(::println)
        check(report.none { it.startsWith("FAIL") }) { "Some extensions didn't load" }
    }
}
