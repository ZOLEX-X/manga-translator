package io.github.zolexx.rawi.translate

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.WString
import io.github.zolexx.rawi.desktop.rawiHome
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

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
            var best = recognize(handle, mode, pixels, w, h)
            // Lettering in an unusual style reads poorly: try it as white letters in dark outlines, and straightened.
            if (!vertical && (best == null || best.second < RETRY_BELOW)) {
                for (variant in listOfNotNull(outlinedLetters(pixels, w, h), straightened(pixels, w, h))) {
                    // Art read this way can come out as words, so a second reading must be a clear one.
                    val again = recognize(handle, mode, variant, w, h)?.takeIf { it.second >= RETRY_ACCEPT } ?: continue
                    if (best == null || again.second > best.second) best = again
                }
            }
            val (text, confidence) = best ?: return@mapNotNull null
            // Spaces Tesseract puts between Japanese or Chinese characters are dropped.
            val clean = BubbleGrouper.joinText(text.split(whitespace))
            // A lone letter, or a run of dashes ("ーーー"), is usually art read as text.
            if (clean.count { it.isLetter() && it !in STROKES } < 2) return@mapNotNull null
            // Light strokes on dark art (hair, sparkles) read as junk far more often, so light text must read cleanly.
            val letterShare = clean.count(Char::isLetter).toFloat() / clean.count { !it.isWhitespace() }
            if (block.light && (confidence < LIGHT_MIN_CONFIDENCE || letterShare < 0.7f)) null else OcrLine(clean, block.box, confidence)
        }

    /** Tesseract's text and mean confidence (0 to 1) for a grayscale image, or null when it reads nothing. */
    private fun recognize(handle: Pointer, mode: Int, pixels: ByteArray, w: Int, h: Int): Pair<String, Float>? {
        lib.TessBaseAPISetPageSegMode(handle, mode)
        lib.TessBaseAPISetImage(handle, pixels, w, h, 1, w)
        lib.TessBaseAPISetSourceResolution(handle, 300)
        try {
            if (lib.TessBaseAPIRecognize(handle, null) != 0) return null
            val raw = lib.TessBaseAPIGetUTF8Text(handle) ?: return null
            val text = try { raw.getString(0, "UTF-8") } finally { lib.TessDeleteText(raw) }
            return text to lib.TessBaseAPIMeanTextConf(handle) / 100f
        } finally {
            lib.TessBaseAPIClear(handle)
        }
    }

    /**
     * Shouted lines and captions are often white letters with a thick black outline, which Tesseract
     * reads as one dark smear. Going in from the edge: the light background, the outlines, then the
     * letters' insides; those turn black on white (the holes of letters like O lie one step deeper).
     * Null when there is nothing outlined.
     */
    internal fun outlinedLetters(pixels: ByteArray, w: Int, h: Int): ByteArray? {
        val light = BooleanArray(w * h) { (pixels[it].toInt() and 0xff) >= 128 }
        val depth = IntArray(w * h) { -1 }
        var wave = ArrayDeque<Int>()
        var next = ArrayDeque<Int>()
        for (x in 0 until w) for (y in listOf(0, h - 1)) seed(y * w + x, light, depth, wave, next)
        for (y in 0 until h) for (x in listOf(0, w - 1)) seed(y * w + x, light, depth, wave, next)
        var level = 0
        while (level <= 2 && (wave.isNotEmpty() || next.isNotEmpty())) {
            while (wave.isNotEmpty()) {
                val p = wave.removeFirst()
                val x = p % w
                for (q in intArrayOf(p - w, p + w, if (x > 0) p - 1 else -1, if (x < w - 1) p + 1 else -1)) {
                    if (q < 0 || q >= w * h || depth[q] >= 0) continue
                    if (light[q] == light[p]) {
                        depth[q] = level
                        wave.addLast(q)
                    } else {
                        depth[q] = level + 1
                        next.addLast(q)
                    }
                }
            }
            wave = next
            next = ArrayDeque()
            level++
        }
        val inside = depth.count { it == 2 }
        if (inside < w * h / 100) return null
        return ByteArray(w * h) { if (depth[it] == 2 && light[it]) 0 else -1 }
    }

    /** Starts the walk in from the edge: light edge pixels are the background, dark ones already an outline. */
    private fun seed(p: Int, light: BooleanArray, depth: IntArray, wave: ArrayDeque<Int>, next: ArrayDeque<Int>) {
        if (depth[p] >= 0) return
        if (light[p]) {
            depth[p] = 0
            wave.addLast(p)
        } else {
            depth[p] = 1
            next.addLast(p)
        }
    }

    /**
     * The block turned level when its text runs at a slant (tilted bubbles), or null when it is level.
     * The slant is the one whose rows of dark pixels stack up most sharply.
     */
    internal fun straightened(pixels: ByteArray, w: Int, h: Int): ByteArray? {
        val angle = slant(pixels, w, h)
        if (abs(angle) < 3) return null
        return rotate(pixels, w, h, -angle.toDouble())
    }

    /** The text's slant in whole degrees, from -25 to 25: positive when lines rise to the right. */
    internal fun slant(pixels: ByteArray, w: Int, h: Int): Int {
        val dark = ArrayList<Int>()
        for (y in 0 until h) for (x in 0 until w) if ((pixels[y * w + x].toInt() and 0xff) < 100) dark += y * w + x
        if (dark.size < 50) return 0
        var bestAngle = 0
        var bestScore = -1.0
        for (angle in -25..25) {
            val t = tan(Math.toRadians(angle.toDouble()))
            val rows = IntArray(h + w)
            val shift = if (t < 0) 0.0 else t * w
            for (p in dark) {
                val row = ((p / w) + (p % w) * t - shift + w).roundToInt().coerceIn(0, rows.lastIndex)
                rows[row]++
            }
            val score = rows.sumOf { it.toDouble() * it }
            if (score > bestScore) {
                bestScore = score
                bestAngle = angle
            }
        }
        return bestAngle
    }

    /** Turns a grayscale image by [degrees] (counterclockwise) about its middle, filling with white. */
    private fun rotate(src: ByteArray, w: Int, h: Int, degrees: Double): ByteArray {
        val r = Math.toRadians(degrees)
        val c = cos(r)
        val s = sin(r)
        val cx = w / 2.0
        val cy = h / 2.0
        return ByteArray(w * h) { i ->
            val x = i % w - cx
            val y = i / w - cy
            val sx = (x * c - y * s + cx).roundToInt()
            val sy = (x * s + y * c + cy).roundToInt()
            if (sx in 0 until w && sy in 0 until h) src[sy * w + sx] else -1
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
    private const val RETRY_BELOW = 0.7f
    private const val RETRY_ACCEPT = 0.6f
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
