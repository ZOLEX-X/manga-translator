package io.github.zolexx.rawi.translate

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.WString
import io.github.zolexx.rawi.desktop.rawiHome
import java.io.File
import kotlin.math.roundToInt

/**
 * Reads text with Tesseract (Apache-2.0), called through JNA. On Windows its DLLs and language data
 * ship in the ocr folder next to Rawi.exe; elsewhere the system's libtesseract and tessdata are used.
 * Not thread-safe: callers read one block at a time.
 */
object Ocr {

    /** Where the language data is; null when none is found. */
    val dataDir: File? by lazy {
        listOfNotNull(
            System.getProperty("rawi.tessdata"),
            rawiHome?.let { "$it/ocr/tessdata" },
            System.getenv("TESSDATA_PREFIX"),
            "/usr/share/tesseract-ocr/5/tessdata",
            "/usr/share/tessdata",
        ).map(::File).firstOrNull { File(it, "eng.traineddata").isFile }?.let(::narrowPath)
    }

    private interface Kernel32 : Library {
        fun GetShortPathNameW(longPath: WString, shortPath: CharArray, size: Int): Int
    }

    /**
     * Tesseract opens its files with ANSI paths on Windows, so a folder with Arabic letters in its name
     * (often the user's own folder) can't be passed. Uses the folder's short 8.3 name, or a copy.
     */
    private fun narrowPath(dir: File): File {
        if (File.separatorChar != '\\' || dir.path.all { it.code < 128 }) return dir
        val buffer = CharArray(1024)
        val n = runCatching {
            Native.load("kernel32", Kernel32::class.java).GetShortPathNameW(WString(dir.path), buffer, buffer.size)
        }.getOrDefault(0)
        if (n in 1 until buffer.size) String(buffer, 0, n).takeIf { p -> p.all { it.code < 128 } }?.let { return File(it) }
        // shortcut: when short names are off, copies the language files to ProgramData; an update with
        // a same-sized file isn't picked up.
        val copy = File(System.getenv("ProgramData") ?: "C:\\ProgramData", "Rawi\\tessdata")
        dir.listFiles { f -> f.name.endsWith(".traineddata") }?.forEach { f ->
            val to = File(copy, f.name)
            if (to.length() != f.length()) {
                copy.mkdirs()
                f.copyTo(to, overwrite = true)
            }
        }
        return copy
    }

    private val lib: TessLib by lazy {
        val options = mapOf(Library.OPTION_STRING_ENCODING to "UTF-8")
        val bundled = rawiHome?.let { File(it, "ocr") }?.listFiles().orEmpty()
        val tess = bundled.firstOrNull { it.name.startsWith("libtesseract") && it.name.endsWith(".dll") }
        if (tess != null) {
            // libtesseract imports leptonica by file name; loading it first lets Windows find it.
            bundled.filter { it.name.startsWith("libleptonica") && it.name.endsWith(".dll") }
                .forEach { NativeLibrary.getInstance(it.absolutePath) }
            Native.load(tess.absolutePath, TessLib::class.java, options)
        } else {
            listOf("tesseract", "libtesseract.so.5").firstNotNullOfOrNull { name ->
                runCatching { Native.load(name, TessLib::class.java, options) }.getOrNull()
            } ?: error("Text reading (Tesseract) isn't installed")
        }
    }

    private val engines = HashMap<String, Pointer>()

    private fun engine(language: String): Pointer = engines.getOrPut(language) {
        val dir = dataDir ?: error("Text reading data isn't installed")
        if (!File(dir, "$language.traineddata").isFile) error("Text reading for $language isn't installed")
        val handle = lib.TessBaseAPICreate() ?: error("Couldn't start text reading")
        if (lib.TessBaseAPIInit3(handle, dir.path, language) != 0) {
            lib.TessBaseAPIDelete(handle)
            error("Couldn't load text reading for $language")
        }
        lib.TessBaseAPISetVariable(handle, "debug_file", if (File.separatorChar == '\\') "NUL" else "/dev/null")
        handle
    }

    /** Tesseract's language and layout for one block of text in [script]. */
    private fun model(script: OcrScript, vertical: Boolean): Pair<String, Int> = when (script) {
        OcrScript.LATIN -> "eng" to PSM_BLOCK
        OcrScript.JAPANESE -> if (vertical) "jpn_vert" to PSM_VERTICAL else "jpn" to PSM_BLOCK
        OcrScript.KOREAN -> "kor" to PSM_BLOCK
        OcrScript.CHINESE -> if (vertical) "chi_sim_vert" to PSM_VERTICAL else "chi_sim" to PSM_BLOCK
        OcrScript.DEVANAGARI -> "hin" to PSM_BLOCK
    }

    /** Reads every block of text [TextFinder] finds in a grayscale image. Boxes are in its pixels. */
    fun read(gray: ByteArray, width: Int, height: Int, script: OcrScript): List<OcrLine> =
        TextFinder.find(gray, width, height).mapNotNull { block ->
            val vertical = script.hasVerticalText && block.box.height > block.box.width * 1.3f
            val (language, mode) = model(script, vertical)
            // Tesseract reads best when letters are about 36 pixels tall.
            val scale = (TARGET_GLYPH / block.glyphHeight).coerceIn(1f, 4f)
            val w = (block.cropWidth * scale).roundToInt()
            val h = (block.cropHeight * scale).roundToInt()
            val pixels = if (scale == 1f) block.pixels else resize(block.pixels, block.cropWidth, block.cropHeight, w, h)
            val handle = engine(language)
            lib.TessBaseAPISetPageSegMode(handle, mode)
            lib.TessBaseAPISetImage(handle, pixels, w, h, 1, w)
            lib.TessBaseAPISetSourceResolution(handle, 300)
            try {
                if (lib.TessBaseAPIRecognize(handle, null) != 0) return@mapNotNull null
                val raw = lib.TessBaseAPIGetUTF8Text(handle) ?: return@mapNotNull null
                val text = try { raw.getString(0, "UTF-8") } finally { lib.TessDeleteText(raw) }
                val confidence = lib.TessBaseAPIMeanTextConf(handle) / 100f
                // Spaces Tesseract puts between Japanese or Chinese characters are dropped.
                val clean = BubbleGrouper.joinText(text.split(whitespace))
                // A lone letter, or a run of dashes ("ーーー"), is usually art read as text.
                if (clean.count { it.isLetter() && it !in STROKES } < 2) return@mapNotNull null
                // Light strokes on dark art (hair, sparkles) read as junk far more often, so light text must read cleanly.
                val letterShare = clean.count(Char::isLetter).toFloat() / clean.count { !it.isWhitespace() }
                if (block.light && (confidence < LIGHT_MIN_CONFIDENCE || letterShare < 0.7f)) null else OcrLine(clean, block.box, confidence)
            } finally {
                lib.TessBaseAPIClear(handle)
            }
        }

    /** Bilinear resize of a grayscale image. */
    private fun resize(src: ByteArray, sw: Int, sh: Int, dw: Int, dh: Int): ByteArray {
        val out = ByteArray(dw * dh)
        for (y in 0 until dh) {
            val fy = ((y + 0.5f) * sh / dh - 0.5f).coerceIn(0f, sh - 1f)
            val y0 = fy.toInt()
            val y1 = minOf(y0 + 1, sh - 1)
            val wy = fy - y0
            for (x in 0 until dw) {
                val fx = ((x + 0.5f) * sw / dw - 0.5f).coerceIn(0f, sw - 1f)
                val x0 = fx.toInt()
                val x1 = minOf(x0 + 1, sw - 1)
                val wx = fx - x0
                fun p(xx: Int, yy: Int) = (src[yy * sw + xx].toInt() and 0xff).toFloat()
                val top = p(x0, y0) * (1 - wx) + p(x1, y0) * wx
                val bottom = p(x0, y1) * (1 - wx) + p(x1, y1) * wx
                out[y * dw + x] = (top * (1 - wy) + bottom * wy).roundToInt().toByte()
            }
        }
        return out
    }

    private val OcrScript.hasVerticalText get() = this == OcrScript.JAPANESE || this == OcrScript.CHINESE
    private val whitespace = Regex("\\s+")
    private const val STROKES = "ー〜～一丨ノ"
    private const val TARGET_GLYPH = 36f
    private const val LIGHT_MIN_CONFIDENCE = 0.65f
    private const val PSM_BLOCK = 6
    private const val PSM_VERTICAL = 5

    @Suppress("FunctionName")
    private interface TessLib : Library {
        fun TessBaseAPICreate(): Pointer?
        fun TessBaseAPIInit3(handle: Pointer, datapath: String, language: String): Int
        fun TessBaseAPISetVariable(handle: Pointer, name: String, value: String): Int
        fun TessBaseAPISetPageSegMode(handle: Pointer, mode: Int)
        fun TessBaseAPISetImage(handle: Pointer, data: ByteArray, width: Int, height: Int, bytesPerPixel: Int, bytesPerLine: Int)
        fun TessBaseAPISetSourceResolution(handle: Pointer, ppi: Int)
        fun TessBaseAPIRecognize(handle: Pointer, monitor: Pointer?): Int
        fun TessBaseAPIGetUTF8Text(handle: Pointer): Pointer?
        fun TessBaseAPIMeanTextConf(handle: Pointer): Int
        fun TessDeleteText(text: Pointer)
        fun TessBaseAPIClear(handle: Pointer)
        fun TessBaseAPIDelete(handle: Pointer)
    }
}
