// The classes Tachiyomi-style extensions are compiled against (extension lib 1.6). Taken from
// Mihon's source-api and network code (Apache-2.0) so the extension binaries link against them.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "eu.kanade.tachiyomi.source"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        minSdk = 27
        consumerProguardFiles("consumer-proguard.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        optIn.add("kotlin.concurrent.atomics.ExperimentalAtomicApi")
    }
}

dependencies {
    api(libs.okhttp)
    // Extensions add Brotli and Zstd decompression to the client themselves.
    api(libs.okhttp.brotli)
    api(libs.okhttp.zstd)
    api(libs.jsoup)
    api(libs.rxjava)
    api(libs.injekt)
    api(libs.quickjs)
    api(libs.coroutines.android)
    api(libs.serialization.json)
    api(libs.serialization.json.okio)
    api(libs.serialization.protobuf)
    api(libs.xmlutil.core)
    api(libs.xmlutil.serialization)
    api(libs.preference)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.runtime)
}
