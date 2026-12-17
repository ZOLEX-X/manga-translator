package io.github.zolexx.rawi.ext

import com.android.apksig.ApkVerifier
import com.android.apksig.apk.ApkUtils
import com.android.apksig.internal.apk.AndroidBinXmlParser
import com.android.apksig.util.DataSources
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/** What Rawi needs from an extension APK: its manifest entries and the key it was signed with. */
class ApkInfo(
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
    val isExtension: Boolean,
    val meta: Map<String, String>,
    val signingKey: String,
)

object ApkFile {
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private const val FEATURE = "tachiyomi.extension"

    /** Checks the APK's signature and reads its manifest. Throws if the signature is broken. */
    fun read(file: File): ApkInfo {
        val verified = ApkVerifier.Builder(file).build().verify()
        check(verified.isVerified) { "The extension's signature doesn't check out (${verified.errors.firstOrNull()})" }
        val cert = verified.signerCertificates.first()
        val key = MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }
        val manifest = RandomAccessFile(file, "r").use { ApkUtils.getAndroidManifest(DataSources.asDataSource(it)) }

        var versionName = ""
        var isExtension = false
        val meta = mutableMapOf<String, String>()
        val parser = AndroidBinXmlParser(manifest.duplicate())
        while (true) {
            val event = parser.next()
            if (event == AndroidBinXmlParser.EVENT_END_DOCUMENT) break
            if (event != AndroidBinXmlParser.EVENT_START_ELEMENT) continue
            val attrs = (0 until parser.attributeCount).associate { i ->
                val value = when (parser.getAttributeValueType(i)) {
                    AndroidBinXmlParser.VALUE_TYPE_STRING -> parser.getAttributeStringValue(i)
                    AndroidBinXmlParser.VALUE_TYPE_INT -> parser.getAttributeIntValue(i).toString()
                    AndroidBinXmlParser.VALUE_TYPE_BOOLEAN -> if (parser.getAttributeBooleanValue(i)) "1" else "0"
                    else -> null
                }
                val ns = parser.getAttributeNamespace(i)
                (if (ns == ANDROID_NS) "android:" else "") + parser.getAttributeName(i) to value
            }
            when (parser.name) {
                "manifest" -> versionName = attrs["android:versionName"].orEmpty()
                "uses-feature" -> if (attrs["android:name"] == FEATURE) isExtension = true
                "meta-data" -> {
                    val name = attrs["android:name"] ?: continue
                    attrs["android:value"]?.let { meta[name] = it }
                }
            }
        }
        return ApkInfo(
            packageName = ApkUtils.getPackageNameFromBinaryAndroidManifest(manifest.duplicate()),
            versionCode = ApkUtils.getLongVersionCodeFromBinaryAndroidManifest(manifest.duplicate()),
            versionName = versionName,
            isExtension = isExtension,
            meta = meta,
            signingKey = key,
        )
    }
}
