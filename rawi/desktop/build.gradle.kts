// Rawi for Windows (and other desktops): a Compose Desktop app that runs the same extensions as the
// Android app. Extension code is converted from Android's format and runs against small stand-ins for
// the Android classes it uses (src/main/kotlin/android, androidx).
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
}

version = "0.15-beta"

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
        optIn.add("kotlin.concurrent.atomics.ExperimentalAtomicApi")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

// Code shared with the Android app, compiled again here. The two extension API files that need a
// WebView or QuickJS have desktop versions with the same names in this module.
val desktopReplaced = setOf(
    "eu/kanade/tachiyomi/network/JavaScriptEngine.kt",
    "eu/kanade/tachiyomi/network/interceptor/CloudflareInterceptor.kt",
)
val sharedAppFiles = setOf(
    "io/github/zolexx/rawi/ext/Repos.kt",
    "io/github/zolexx/rawi/data/Library.kt",
    "io/github/zolexx/rawi/data/Stats.kt",
    "io/github/zolexx/rawi/data/Tracking.kt",
    "io/github/zolexx/rawi/data/Downloads.kt",
    "io/github/zolexx/rawi/data/Sync.kt",
    "io/github/zolexx/rawi/data/SeriesGroups.kt",
    "io/github/zolexx/rawi/data/Updates.kt",
    "io/github/zolexx/rawi/reader/ChapterLoader.kt",
    "io/github/zolexx/rawi/reader/Panels.kt",
    "io/github/zolexx/rawi/ui/AppIcons.kt",
    "io/github/zolexx/rawi/ui/PageTurn.kt",
    "io/github/zolexx/rawi/ui/screens/AdultSources.kt",
    "io/github/zolexx/rawi/ui/screens/AiModelPicker.kt",
    "io/github/zolexx/rawi/ui/screens/BrowseScreen.kt",
    "io/github/zolexx/rawi/ui/screens/UpdatesScreen.kt",
    "io/github/zolexx/rawi/ui/screens/FilterSheet.kt",
    "io/github/zolexx/rawi/ui/screens/GlobalSearchScreen.kt",
    "io/github/zolexx/rawi/ui/screens/HistoryScreen.kt",
    "io/github/zolexx/rawi/ui/screens/LibraryScreen.kt",
    "io/github/zolexx/rawi/ui/screens/ListDialogs.kt",
    "io/github/zolexx/rawi/ui/screens/MangaScreen.kt",
    "io/github/zolexx/rawi/ui/screens/SourceScreen.kt",
    "io/github/zolexx/rawi/ui/screens/SourceSettingsScreen.kt",
    "io/github/zolexx/rawi/ui/screens/SyncDialog.kt",
    "io/github/zolexx/rawi/ui/screens/TrackingDialog.kt",
    "io/github/zolexx/rawi/translate/AiTranslator.kt",
    "io/github/zolexx/rawi/translate/BubbleGrouper.kt",
    "io/github/zolexx/rawi/translate/ChapterTranslator.kt",
    "io/github/zolexx/rawi/translate/Corrections.kt",
    "io/github/zolexx/rawi/translate/ReadAloud.kt",
    "io/github/zolexx/rawi/translate/SeriesMemory.kt",
    "io/github/zolexx/rawi/translate/TextCleanup.kt",
    "io/github/zolexx/rawi/translate/TranslateEngines.kt",
    "io/github/zolexx/rawi/translate/TranslateIcon.kt",
    "io/github/zolexx/rawi/translate/TranslateLanguages.kt",
    "io/github/zolexx/rawi/translate/TranslationCache.kt",
)

sourceSets.main {
    // The bubble fonts, shared with the Android app's assets.
    resources.srcDir("../app/src/main/assets")
    kotlin.srcDir("../extension-api/src/main/kotlin")
    kotlin.srcDir("../app/src/main/java")
    kotlin.exclude { el ->
        val path = el.file.invariantSeparatorsPath
        when {
            el.isDirectory -> false
            "/extension-api/src/" in path -> el.relativePath.pathString in desktopReplaced
            "/app/src/main/java/" in path -> el.relativePath.pathString !in sharedAppFiles
            else -> false
        }
    }
}

dependencies {
    implementation(compose.desktop.common)
    implementation(compose.material3)
    implementation(libs.desktop.icons)
    runtimeOnly(compose.desktop.currentOs)

    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.coroutines.core)
    implementation(libs.coroutines.swing)

    // What extensions are compiled against: keep in step with extension-api.
    implementation(libs.okhttp)
    implementation(libs.okhttp.brotli)
    implementation(libs.okhttp.zstd)
    implementation(libs.jsoup)
    implementation(libs.rxjava)
    implementation(libs.injekt)
    implementation(libs.serialization.json)
    implementation(libs.serialization.json.okio)
    implementation(libs.serialization.protobuf)
    implementation(libs.xmlutil.core.jvm)
    implementation(libs.xmlutil.serialization)
    implementation(libs.rhino)
    implementation(libs.jna)

    implementation(libs.dex2jar)
    implementation(libs.dexlib2)
    implementation(libs.apksig)

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotest.assertions)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.test { useJUnitPlatform() }

compose.desktop {
    application {
        mainClass = "io.github.zolexx.rawi.MainKt"
    }
}

// Jars for the Windows build: the same libraries, with the Windows graphics library instead of this machine's.
val windowsClasspath: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    extendsFrom(configurations.implementation.get())
    val runtime = configurations.runtimeClasspath.get().attributes
    attributes {
        runtime.keySet().forEach {
            @Suppress("UNCHECKED_CAST")
            attribute(it as Attribute<Any>, runtime.getAttribute(it)!!)
        }
    }
}

dependencies {
    windowsClasspath(compose.desktop.windows_x64)
}

// Libraries for Windows, minus JetBrains' empty forwarding jars, which share file names with the real ones.
val windowsLibs = windowsClasspath.incoming.artifactView {
    componentFilter { id -> !(id is ModuleComponentIdentifier && id.group == "org.jetbrains.compose.runtime") }
}.files

/** The graphics library's natives for Windows x64 only; the published jar holds every OS (~100 MB). */
val skikoWindows by tasks.registering(Jar::class) {
    val all = windowsLibs.filter { it.name.startsWith("skiko-awt-runtime-all") }
    from({ all.map { zipTree(it) } }) {
        exclude("*linux*", "*macos*", "*arm64*")
    }
    archiveFileName = provider { all.single().name }
    destinationDirectory = layout.buildDirectory.dir("skiko-windows")
}

/** Puts Rawi's jar and every library it needs on Windows in build/windows/app. See windows/package.sh. */
val stageWindows by tasks.registering(Sync::class) {
    from(tasks.jar)
    from(windowsLibs.filter { !it.name.startsWith("skiko-awt-runtime-all") })
    from(skikoWindows)
    into(layout.buildDirectory.dir("windows/app"))
}

// Tesseract for Windows: the x64 DLLs that tess4j and lept4j publish. The language files come from the
// system's tessdata; see windows/package.sh.
val windowsOcr: Configuration by configurations.creating { isTransitive = false }

dependencies {
    windowsOcr(libs.tess4j)
    windowsOcr(libs.lept4j)
}

/** Puts the OCR DLLs in build/windows/ocr. */
val stageWindowsOcr by tasks.registering(Sync::class) {
    from({ windowsOcr.map { zipTree(it) } }) {
        include("win32-x86-64/*.dll")
        eachFile { path = name }
        includeEmptyDirs = false
    }
    into(layout.buildDirectory.dir("windows/ocr"))
}
