package io.github.zolexx.rawi.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.AUTO_SCROLL_SPEEDS
import io.github.zolexx.rawi.data.PAGE_SIZES
import io.github.zolexx.rawi.data.ReadingMode
import io.github.zolexx.rawi.data.Tracking
import io.github.zolexx.rawi.reader.ChapterLoader
import io.github.zolexx.rawi.reader.Panel
import io.github.zolexx.rawi.reader.Panels
import io.github.zolexx.rawi.translate.ChapterTranslator
import io.github.zolexx.rawi.translate.Corrections
import io.github.zolexx.rawi.translate.PageLine
import io.github.zolexx.rawi.translate.SpeechException
import io.github.zolexx.rawi.translate.TranslateConfig
import io.github.zolexx.rawi.translate.TranslateIcon
import io.github.zolexx.rawi.translate.readAloud
import io.github.zolexx.rawi.ui.CompareIcon
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.LocalToggleFullScreen
import io.github.zolexx.rawi.ui.Message
import io.github.zolexx.rawi.ui.PageTurn
import io.github.zolexx.rawi.ui.Screen
import io.github.zolexx.rawi.ui.Toasts
import io.github.zolexx.rawi.ui.VolumeIcon
import io.github.zolexx.rawi.ui.formatEta
import io.github.zolexx.rawi.ui.sharpen
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image

/** A pause-key press shorter than this is a tap (pause or resume); longer is a hold (pause while held). */
private const val PAUSE_HOLD_MS = 300L

/** Reading time counts between page turns, up to this long, so a reader left open doesn't count. */
private const val IDLE_CAP_MS = 120_000L

/** Tall webtoon pages are cut into pieces this tall; graphics cards can't draw much taller images. */
private const val SLICE = 4096

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun ReaderScreen(screen: Screen.Reader) {
    val nav = LocalNav.current
    val source = Rawi.extensions.source(screen.ref.sourceId)
    if (source == null) {
        Message("This source isn't installed", action = "Back" to { nav.pop() })
        return
    }
    val scope = rememberCoroutineScope()
    var chapterIndex by remember { mutableIntStateOf(screen.index) }
    val chapter = screen.chapters[chapterIndex]
    val loader = remember(chapterIndex) { ChapterLoader(source, chapter, scope, Rawi.downloads.pageFiles(screen.ref, chapter.url)) }
    var count by remember(chapterIndex) { mutableStateOf<Int?>(null) }
    var error by remember(chapterIndex) { mutableStateOf<String?>(null) }
    var attempt by remember(chapterIndex) { mutableIntStateOf(0) }
    var current by remember(chapterIndex) { mutableIntStateOf(if (chapterIndex == screen.index) screen.page else 0) }
    var finished by remember(chapterIndex) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(true) }
    val mode by Rawi.settings.readingMode.state.collectAsState()
    val turns = remember { MutableSharedFlow<Int>(extraBufferCapacity = 4) }
    val focus = remember { FocusRequester() }
    var fixing by remember { mutableStateOf<Int?>(null) }
    var autoScroll by remember { mutableStateOf(false) }
    val speed by Rawi.settings.autoScrollSpeed.state.collectAsState()
    // The pause key: a tap pauses or resumes, holding it pauses until it is let go.
    var paused by remember { mutableStateOf(false) }
    val pauseKey by Rawi.settings.autoScrollPauseKey.state.collectAsState()
    var pauseDownAt by remember { mutableLongStateOf(0L) }
    var pausedBeforeDown by remember { mutableStateOf(false) }
    LaunchedEffect(autoScroll) {
        paused = false
        pauseDownAt = 0L
    }
    // Page size, kept per series: the buttons in the bottom bar or Ctrl + mouse wheel change it.
    val sizePref = remember(screen.ref.seriesId) { Rawi.settings.pageSize(screen.ref.seriesId) }
    val pageSize by sizePref.state.collectAsState()
    fun zoom(factor: Float) = sizePref.set(((pageSize * factor * 20).roundToInt() / 20f).coerceIn(PAGE_SIZES))
    fun changeSpeed(step: Int) {
        val i = AUTO_SCROLL_SPEEDS.indexOfFirst { it >= speed }.let { if (it < 0) AUTO_SCROLL_SPEEDS.lastIndex else it }
        Rawi.settings.autoScrollSpeed.set(AUTO_SCROLL_SPEEDS[(i + step).coerceIn(0, AUTO_SCROLL_SPEEDS.lastIndex)])
    }

    // Every translation setting is part of the key, so changing one restarts translation.
    val translateOn by Rawi.settings.translateOn.state.collectAsState()
    val engine by Rawi.settings.translateEngine.state.collectAsState()
    val target by Rawi.settings.translateTarget.state.collectAsState()
    val sourceLang by Rawi.settings.translateSource.state.collectAsState()
    val provider by Rawi.settings.aiProvider.state.collectAsState()
    val font by Rawi.settings.bubbleFont.state.collectAsState()
    val sfx by Rawi.settings.translateSfx.state.collectAsState()
    val savedTranslated = remember(chapterIndex) { Rawi.downloads.info(screen.ref, chapter.url)?.translatedTo != null }
    val translator = remember(loader, translateOn, engine, target, sourceLang, provider, font, sfx) {
        // A chapter saved translated is already done.
        if (!translateOn || savedTranslated) null else ChapterTranslator(
            Rawi.app, scope, loader, TranslateConfig.current(screen.ref.seriesId, source.lang),
        )
    }
    DisposableEffect(translator) {
        translator?.focus = current
        translator?.start()
        onDispose { translator?.stop() }
    }
    LaunchedEffect(translator, current) { translator?.focus = current }
    // Compare: the original pages for a moment (O), or each original next to its translation (S).
    var showOriginal by remember { mutableStateOf(false) }
    val sideBySide by Rawi.settings.compareSideBySide.state.collectAsState()
    val panelByPanel by Rawi.settings.panelByPanel.state.collectAsState()
    val book by Rawi.settings.bookTurn.state.collectAsState()
    var panelLabel by remember(chapterIndex) { mutableStateOf<String?>(null) }
    val pageMode = if (translator == null) PageMode.SINGLE else if (showOriginal) PageMode.ORIGINAL else if (sideBySide) PageMode.BOTH else PageMode.SINGLE
    // Read aloud (R): the reader follows the page being read.
    var reading by remember(chapterIndex) { mutableStateOf(false) }
    var readingPage by remember { mutableIntStateOf(0) }
    val jumps = remember { MutableSharedFlow<Int>(extraBufferCapacity = 1) }
    LaunchedEffect(reading, translator) {
        if (!reading) return@LaunchedEffect
        val pages = count
        when {
            translator == null || pages == null ->
                Toasts.show(if (savedTranslated) "Read aloud works on chapters translated while you read" else "Turn on translation (T) to read aloud")
            else -> try {
                autoScroll = false
                readAloud(translator, current, pages) { page ->
                    readingPage = page
                    if (page != current) {
                        current = page
                        jumps.tryEmit(page)
                    }
                }
            } catch (e: SpeechException) {
                Toasts.show(e.message ?: "Read aloud stopped")
            }
        }
        reading = false
    }
    val toggleFullScreen = LocalToggleFullScreen.current
    // Chapters are listed newest first: the next chapter is the one before in the list.
    val hasNext = chapterIndex > 0
    val hasPrevious = chapterIndex < screen.chapters.lastIndex

    LaunchedEffect(loader, attempt) {
        error = null
        try {
            count = loader.pages().size
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.message ?: e.javaClass.simpleName
        }
    }

    // Progress, reading time and tracking, as in the Android reader.
    val clock = remember { longArrayOf(System.currentTimeMillis()) }
    fun activeMs(): Long {
        val now = System.currentTimeMillis()
        return (now - clock[0]).coerceIn(0, IDLE_CAP_MS).also { clock[0] = now }
    }
    var lastPage by remember(chapterIndex) { mutableIntStateOf(-1) }
    val tracked = remember(chapterIndex) { booleanArrayOf(false) }
    LaunchedEffect(current, count, finished) {
        val pages = count ?: return@LaunchedEffect
        val turned = if (lastPage != -1 && lastPage != current) 1 else 0
        lastPage = current
        val readMs = activeMs()
        val done = finished || current >= pages - 1
        withContext(Dispatchers.IO) {
            Rawi.library.saveProgress(screen.ref, chapter.url, chapter.name, current, finished = done, readMs = readMs, pagesRead = turned)
        }
        if (done && !tracked[0]) {
            tracked[0] = true
            Rawi.scope.launch(Dispatchers.IO) { Tracking.chapterRead(screen.ref, chapter) }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            val ms = activeMs()
            Rawi.scope.launch(Dispatchers.IO) { Rawi.library.addReadingTime(ms) }
        }
    }
    // Buttons and the fix sheet take keyboard focus; give it back so the reader keys keep working.
    LaunchedEffect(menu, fixing, translator, autoScroll, paused) { if (fixing == null) focus.requestFocus() }
    // In page modes auto-scroll turns the page: every 8 seconds at 1×.
    LaunchedEffect(autoScroll, paused, speed, mode, chapterIndex) {
        if (!autoScroll || paused || mode == ReadingMode.WEBTOON) return@LaunchedEffect
        while (true) {
            delay((8000 * 80 / speed).toLong())
            turns.emit(1)
        }
    }

    fun openChapter(index: Int) {
        chapterIndex = index
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            // Seen before the pages, so Ctrl + wheel resizes instead of scrolling.
            .onPointerEvent(PointerEventType.Scroll, PointerEventPass.Initial) { e ->
                if (!e.keyboardModifiers.isCtrlPressed) return@onPointerEvent
                val dy = e.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                if (dy != 0f) zoom(if (dy < 0) 1.1f else 1 / 1.1f)
                e.changes.forEach { it.consume() }
            }
            .onPreviewKeyEvent { e ->
                if (autoScroll && e.key.nativeKeyCode == pauseKey) {
                    when (e.type) {
                        // Held keys repeat their key-down; only the first counts.
                        KeyEventType.KeyDown -> if (pauseDownAt == 0L) {
                            pauseDownAt = System.currentTimeMillis()
                            pausedBeforeDown = paused
                            paused = true
                        }
                        KeyEventType.KeyUp -> if (pauseDownAt != 0L) {
                            val tap = System.currentTimeMillis() - pauseDownAt < PAUSE_HOLD_MS
                            paused = if (tap) !pausedBeforeDown else pausedBeforeDown
                            pauseDownAt = 0L
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val rtl = mode == ReadingMode.PAGED_RTL
                val step = when (e.key) {
                    Key.DirectionDown, Key.PageDown, Key.Spacebar -> 1
                    Key.DirectionUp, Key.PageUp -> -1
                    Key.DirectionRight -> if (rtl) -1 else 1
                    Key.DirectionLeft -> if (rtl) 1 else -1
                    else -> 0
                }
                when {
                    step != 0 -> turns.tryEmit(step)
                    e.key == Key.F11 || e.key == Key.F -> toggleFullScreen()
                    e.key == Key.M -> menu = !menu
                    e.key == Key.T -> Rawi.settings.translateOn.set(!translateOn)
                    e.key == Key.O && translator != null -> showOriginal = !showOriginal
                    e.key == Key.S && translator != null -> {
                        showOriginal = false
                        Rawi.settings.compareSideBySide.set(!sideBySide)
                    }
                    e.key == Key.R -> reading = !reading
                    e.key == Key.P -> Rawi.settings.panelByPanel.set(!panelByPanel)
                    e.key == Key.B -> Rawi.settings.bookTurn.set(!book)
                    e.key == Key.A -> autoScroll = !autoScroll
                    e.key == Key.Equals || e.key == Key.Plus || e.key == Key.NumPadAdd -> changeSpeed(1)
                    e.key == Key.Minus || e.key == Key.NumPadSubtract -> changeSpeed(-1)
                    else -> return@onPreviewKeyEvent false
                }
                true
            },
    ) {
        val pages = count
        when {
            error != null -> Message(
                "Couldn't open ${chapter.name}",
                error,
                action = "Try again" to { attempt++ },
                secondAction = "Back" to { nav.pop() },
            )
            pages == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            pages == 0 -> Message("This chapter has no pages", action = "Back" to { nav.pop() })
            mode == ReadingMode.WEBTOON -> WebtoonReader(
                loader, translator, pageMode, pages, current, turns, jumps,
                zoom = pageSize,
                hasNext = hasNext,
                autoScroll = autoScroll && !paused,
                speed = speed,
                onAutoEnd = { autoScroll = false },
                onPage = { current = it },
                onEnd = { finished = true },
                onNext = { openChapter(chapterIndex - 1) },
                onTap = { menu = !menu },
            )
            else -> PagedReader(
                loader, translator, pageMode, pages, current, turns,
                zoom = pageSize,
                rtl = mode == ReadingMode.PAGED_RTL,
                panelByPanel = panelByPanel && pageMode != PageMode.BOTH,
                book = book,
                onPanel = { panelLabel = it },
                onPage = { current = it },
                onPastEnd = {
                    finished = true
                    if (hasNext) openChapter(chapterIndex - 1)
                },
                onTap = { menu = !menu },
            )
        }

        AnimatedVisibility(menu, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
            TopAppBar(
                title = {
                    Column {
                        Text(screen.ref.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text(chapter.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    }
                },
                navigationIcon = { IconButton({ nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    FilledIconToggleButton(checked = translateOn, onCheckedChange = { Rawi.settings.translateOn.set(it) }) {
                        Icon(TranslateIcon, if (translateOn) "Stop translating (T)" else "Translate (T)")
                    }
                    if (translator != null) {
                        TextButton({ fixing = current }) { Text("Fix text") }
                        FilledIconToggleButton(checked = reading, onCheckedChange = { reading = it }) {
                            Icon(VolumeIcon, if (reading) "Stop reading aloud (R)" else "Read aloud (R)")
                        }
                        CompareMenu(pageMode) { picked ->
                            showOriginal = picked == PageMode.ORIGINAL
                            if (picked != PageMode.ORIGINAL) Rawi.settings.compareSideBySide.set(picked == PageMode.BOTH)
                        }
                    }
                    IconButton({ autoScroll = !autoScroll }) {
                        Icon(Icons.Default.PlayArrow, if (autoScroll) "Stop auto-scroll (A)" else "Auto-scroll (A)")
                    }
                    IconButton({ openChapter(chapterIndex + 1) }, enabled = hasPrevious) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous chapter")
                    }
                    IconButton({ openChapter(chapterIndex - 1) }, enabled = hasNext) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next chapter")
                    }
                    ModeMenu()
                    TextButton(toggleFullScreen) { Text("Full screen") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.95f)),
            )
        }
        translator?.let {
            TranslationBar(it, Modifier.align(Alignment.BottomCenter).padding(bottom = if (menu) 88.dp else 16.dp))
        }
        if (autoScroll) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f),
                shape = MaterialTheme.shapes.large,
                // Sits above the translation bar, which is centred at the bottom.
                modifier = Modifier.align(Alignment.BottomStart)
                    .padding(start = 16.dp, bottom = if (translator == null) 16.dp else if (menu) 148.dp else 76.dp),
            ) {
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (paused) "Paused" else "Auto-scroll", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelLarge)
                    TextButton({ paused = !paused }) { Text((if (paused) "Go on" else "Pause") + " (${keyName(pauseKey)})") }
                    TextButton({ changeSpeed(-1) }, enabled = speed > AUTO_SCROLL_SPEEDS.first()) { Text("−", style = MaterialTheme.typography.titleLarge) }
                    Text(speedLabel(speed), style = MaterialTheme.typography.labelLarge)
                    TextButton({ changeSpeed(1) }, enabled = speed < AUTO_SCROLL_SPEEDS.last()) { Text("+", style = MaterialTheme.typography.titleLarge) }
                    TextButton({ autoScroll = false }) { Text("Stop") }
                }
            }
        }
        if (reading) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 24.dp, bottom = if (menu) 88.dp else 16.dp),
            ) {
                Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(VolumeIcon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("Reading page ${readingPage + 1} aloud", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelLarge)
                    TextButton({ reading = false }) { Text("Stop (R)") }
                }
            }
        }
        fixing?.let { index ->
            translator?.let { t ->
                FixTranslationSheet(index, t, screen.ref.seriesId, target.code) { fixing = null }
            } ?: run { fixing = null }
        }
        if (pages != null && pages > 0) {
            AnimatedVisibility(menu, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.95f), shape = MaterialTheme.shapes.large, modifier = Modifier.padding(16.dp).width(760.dp)) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        val panelText = panelLabel?.takeIf { mode != ReadingMode.WEBTOON && panelByPanel }?.let { " · $it" } ?: ""
                        Text("${current + 1} / $pages$panelText", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.width(12.dp))
                        if (pages > 1) {
                            Slider(
                                value = current.toFloat(),
                                onValueChange = { current = it.toInt().coerceIn(0, pages - 1) },
                                valueRange = 0f..(pages - 1).toFloat(),
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text("Page size", style = MaterialTheme.typography.labelLarge)
                        TextButton({ zoom(1 / 1.1f) }, enabled = pageSize > PAGE_SIZES.start) { Text("−", style = MaterialTheme.typography.titleLarge) }
                        // Click the size to go back to normal.
                        TextButton({ sizePref.set(1f) }) { Text("${(pageSize * 100).roundToInt()}%") }
                        TextButton({ zoom(1.1f) }, enabled = pageSize < PAGE_SIZES.endInclusive) { Text("+", style = MaterialTheme.typography.titleLarge) }
                    }
                }
            }
        }
    }
}

/** How a page shows: as read (translated when ready), the original only, or both side by side. */
private enum class PageMode { SINGLE, ORIGINAL, BOTH }

@Composable
private fun CompareMenu(now: PageMode, onPick: (PageMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(CompareIcon, "Compare with the original (O, S)") }
        DropdownMenu(open, { open = false }) {
            listOf(
                PageMode.SINGLE to "Translation",
                PageMode.ORIGINAL to "Original (O)",
                PageMode.BOTH to "Side by side (S)",
            ).forEach { (mode, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    leadingIcon = { RadioButton(now == mode, null) },
                    onClick = {
                        onPick(mode)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ModeMenu() {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton({ open = true }) { Text("Mode") }
        DropdownMenu(open, { open = false }) {
            ReadingMode.entries.forEach { m ->
                DropdownMenuItem(text = { Text(m.label) }, onClick = {
                    Rawi.settings.readingMode.set(m)
                    open = false
                })
            }
            HorizontalDivider()
            val panels by Rawi.settings.panelByPanel.state.collectAsState()
            DropdownMenuItem(
                text = { Text("Panel by panel (P)") },
                leadingIcon = { Checkbox(panels, null) },
                onClick = { Rawi.settings.panelByPanel.set(!panels) },
            )
            val book by Rawi.settings.bookTurn.state.collectAsState()
            DropdownMenuItem(
                text = { Text("Turn pages like a book (B)") },
                leadingIcon = { Checkbox(book, null) },
                onClick = { Rawi.settings.bookTurn.set(!book) },
            )
        }
    }
}

@Composable
private fun WebtoonReader(
    loader: ChapterLoader,
    translator: ChapterTranslator?,
    view: PageMode,
    count: Int,
    start: Int,
    turns: MutableSharedFlow<Int>,
    jumps: MutableSharedFlow<Int>,
    zoom: Float,
    hasNext: Boolean,
    autoScroll: Boolean,
    speed: Float,
    onAutoEnd: () -> Unit,
    onPage: (Int) -> Unit,
    onEnd: () -> Unit,
    onNext: () -> Unit,
    onTap: () -> Unit,
) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = start.coerceIn(0, count - 1))
    val density = LocalDensity.current.density
    LaunchedEffect(autoScroll, speed) {
        if (!autoScroll) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            // A mouse-wheel scroll interrupts one step; auto-scroll then carries on from there.
            val moved = try {
                list.scrollBy(speed * density * (now - last) / 1_000_000_000f)
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                null
            }
            last = now
            if (moved == 0f && !list.canScrollForward) {
                onAutoEnd()
                break
            }
        }
    }
    val width by Rawi.settings.pageWidth.state.collectAsState()
    val first by remember { derivedStateOf { list.firstVisibleItemIndex } }
    val atEnd by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.any { it.index == count } } }
    LaunchedEffect(first) { onPage(first.coerceAtMost(count - 1)) }
    LaunchedEffect(atEnd) { if (atEnd) onEnd() }
    LaunchedEffect(list) {
        turns.collect { step -> list.animateScrollBy(step * list.layoutInfo.viewportSize.height * 0.85f) }
    }
    LaunchedEffect(list) { jumps.collect { list.animateScrollToItem(it) } }
    // The slider jumps here; scrolling itself also reports the page, so only jump when far off.
    LaunchedEffect(start) { if (kotlin.math.abs(start - list.firstVisibleItemIndex) > 1) list.scrollToItem(start) }
    val sideways = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onTap() } }, contentAlignment = Alignment.TopCenter) {
        // Side by side, each page is as wide as a page alone, as long as both fit the window at 100%.
        val single = maxWidth * width.fraction * zoom
        val pageWidth = if (view == PageMode.BOTH) minOf(single * 2, maxWidth * zoom) else single
        // Pages wider than the window scroll sideways (Shift + wheel), starting from the middle.
        val wide = pageWidth > maxWidth
        LaunchedEffect(wide, pageWidth) { if (wide) sideways.scrollTo(sideways.maxValue / 2) }
        LazyColumn(
            Modifier.then(if (wide) Modifier.horizontalScroll(sideways) else Modifier).fillMaxHeight().width(pageWidth),
            state = list,
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(count) { index -> WebtoonPage(loader, translator, index, view) }
            item {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("End of chapter", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    if (hasNext) Button(onNext) { Text("Next chapter") } else Text("This is the latest chapter", color = Color.White.copy(alpha = 0.7f))
                }
            }
        }
        // The page area is always black, so the bar is light whatever the theme.
        VerticalScrollbar(
            rememberScrollbarAdapter(list),
            Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            style = LocalScrollbarStyle.current.copy(unhoverColor = Color.White.copy(alpha = 0.3f), hoverColor = Color.White.copy(alpha = 0.6f)),
        )
    }
}

@Composable
private fun WebtoonPage(loader: ChapterLoader, translator: ChapterTranslator?, index: Int, view: PageMode) {
    if (view == PageMode.BOTH) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.weight(1f)) { WebtoonImage(rememberPage(loader, translator, index, original = true)) }
            Box(Modifier.weight(1f)) { WebtoonImage(rememberPage(loader, translator, index, original = false)) }
        }
    } else {
        WebtoonImage(rememberPage(loader, translator, index, original = view == PageMode.ORIGINAL))
    }
}

@Composable
private fun WebtoonImage(state: PageState) {
    val slices = state.slices
    when {
        slices != null -> Column {
            val sharpen by Rawi.settings.sharpen.state.collectAsState()
            slices.forEach { slice ->
                Image(
                    slice, null,
                    Modifier.fillMaxWidth().aspectRatio(slice.width.toFloat() / slice.height).sharpen(slice.width, slice.height, sharpen.amount),
                    contentScale = ContentScale.FillWidth,
                )
            }
        }
        else -> PagePlaceholder(state, Modifier.fillMaxWidth().height(900.dp))
    }
}

@Composable
private fun PagedReader(
    loader: ChapterLoader,
    translator: ChapterTranslator?,
    view: PageMode,
    count: Int,
    current: Int,
    turns: MutableSharedFlow<Int>,
    zoom: Float,
    rtl: Boolean,
    panelByPanel: Boolean,
    book: Boolean,
    onPanel: (String?) -> Unit,
    onPage: (Int) -> Unit,
    onPastEnd: () -> Unit,
    onTap: () -> Unit,
) {
    val page = current.coerceIn(0, count - 1)
    // Panel by panel: the panels found on each page and the one shown. Going back starts at a page's last panel.
    val found = remember(loader, rtl) { mutableStateMapOf<Int, List<Panel>>() }
    var backTo by remember { mutableIntStateOf(-1) }
    var panel by remember(page) { mutableIntStateOf(if (backTo == page) Int.MAX_VALUE else 0) }
    val panels = if (panelByPanel) found[page].orEmpty() else emptyList()
    val shown = if (panels.isEmpty()) -1 else panel.coerceIn(0, panels.lastIndex)
    LaunchedEffect(shown, panels.size) { onPanel(if (shown < 0) null else "panel ${shown + 1} of ${panels.size}") }
    DisposableEffect(Unit) { onDispose { onPanel(null) } }
    // Reads the panel state afresh, so quick key presses each move one panel. A lambda, not a local
    // fun: Compose remembers a reference to a local fun once, with the page it first saw.
    val go = { step: Int ->
        val list = if (panelByPanel) found[page].orEmpty() else emptyList()
        val nextPanel = if (list.isEmpty()) -1 else panel.coerceIn(0, list.lastIndex) + step
        val next = page + step
        when {
            nextPanel in list.indices -> panel = nextPanel
            next >= count -> onPastEnd()
            next >= 0 -> {
                backTo = if (step < 0) next else -1
                onPage(next)
            }
        }
    }
    val turn by rememberUpdatedState(go)
    // One collector for the whole chapter: turns sent while it restarted would be lost.
    LaunchedEffect(turns) { turns.collect { turn(it) } }
    // The next pages download while this one is read.
    LaunchedEffect(page) {
        for (i in page + 1..minOf(page + 2, count - 1)) launch { runCatching { loader.bytes(i) } }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().pointerInput(rtl) {
            detectTapGestures { offset ->
                val third = size.width / 3f
                when {
                    offset.x < third -> turn(if (rtl) 1 else -1)
                    offset.x > third * 2 -> turn(if (rtl) -1 else 1)
                    else -> onTap()
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        // Book turns keep the page that turns away on screen for a moment, shown whole.
        PageTurn(page, book, rtl, Modifier.fillMaxSize()) { p, turn ->
            val here = p == page
            val states = if (view == PageMode.BOTH) {
                listOf(rememberPage(loader, translator, p, original = true), rememberPage(loader, translator, p, original = false))
            } else {
                listOf(rememberPage(loader, translator, p, original = view == PageMode.ORIGINAL))
            }
            // A zoomed page is dragged to see its edges; the pan resets on each page and size.
            var pan by remember(p, zoom) { mutableStateOf(Offset.Zero) }
            val maxX = constraints.maxWidth * (zoom - 1).coerceAtLeast(0f) / 2
            val maxY = constraints.maxHeight * (zoom - 1).coerceAtLeast(0f) / 2
            val waiting = states.firstOrNull { it.full == null }
            val image = states.singleOrNull()?.full
            if (here && panelByPanel && image != null && p !in found) {
                LaunchedEffect(image) {
                    found[p] = withContext(Dispatchers.Default) {
                        val bitmap = image.asSkiaBitmap()
                        Panels.find(bitmap.width, bitmap.height, rtl) { x, y -> bitmap.getColor(x, y) }
                    }
                }
            }
            // The shown panel, as large as fits, for the page drawn fitted in the middle of the view.
            val panelZoom = if (here && shown >= 0 && image != null) {
                val viewW = constraints.maxWidth.toFloat()
                val viewH = constraints.maxHeight.toFloat()
                val fit = minOf(viewW / image.width, viewH / image.height)
                val w = image.width * fit
                val h = image.height * fit
                Panels.zoom(panels[shown], (viewW - w) / 2, (viewH - h) / 2, w, h, viewW, viewH)
            } else {
                null
            }
            val panelScale by animateFloatAsState(panelZoom?.scale ?: 1f)
            val panelX by animateFloatAsState(panelZoom?.x ?: 0f)
            val panelY by animateFloatAsState(panelZoom?.y ?: 0f)
            if (waiting == null) {
                // The box that turns is the size of the drawn page, so a book turn pivots on the page's own edge.
                val ratio = states.sumOf { it.full!!.width } / states.maxOf { it.full!!.height }.toFloat()
                Box(
                    Modifier.fillMaxSize().pointerInput(p, zoom) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            pan = Offset((pan.x + drag.x).coerceIn(-maxX, maxX), (pan.y + drag.y).coerceIn(-maxY, maxY))
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        turn.aspectRatio(ratio)
                            .graphicsLayer {
                                if (panelZoom != null || panelScale != 1f) {
                                    scaleX = panelScale
                                    scaleY = panelScale
                                    translationX = panelX
                                    translationY = panelY
                                } else {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = pan.x
                                    translationY = pan.y
                                }
                            },
                    ) {
                        val sharpen by Rawi.settings.sharpen.state.collectAsState()
                        states.forEach {
                            val image = it.full!!
                            Image(image, null, Modifier.weight(1f).fillMaxHeight().sharpen(image.width, image.height, sharpen.amount), contentScale = ContentScale.Fit)
                        }
                    }
                }
            } else {
                PagePlaceholder(waiting, turn.fillMaxSize())
            }
        }
    }
}

private class PageState {
    var full by mutableStateOf<ImageBitmap?>(null)
    var slices by mutableStateOf<List<ImageBitmap>?>(null)
    var error by mutableStateOf<String?>(null)
    var retry by mutableIntStateOf(0)
}

@Composable
private fun rememberPage(loader: ChapterLoader, translator: ChapterTranslator?, index: Int, original: Boolean = false): PageState {
    val state = remember(loader, index) { PageState() }
    val ready by (translator?.ready ?: remember { MutableStateFlow(emptyMap<Int, String>()) }).collectAsState()
    val key = if (original) null else ready[index]
    // The shown image stays until the new one is decoded, so swapping in a translation doesn't flash.
    LaunchedEffect(loader, index, state.retry, key, translator) {
        state.error = null
        try {
            val translated = if (key != null) translator?.image(index) else null
            val bytes = translated ?: loader.bytes(index)
            withContext(Dispatchers.Default) {
                val bitmap = Bitmap.makeFromImage(Image.makeFromEncoded(bytes))
                bitmap.setImmutable()
                state.slices = if (bitmap.height <= SLICE) {
                    listOf(bitmap.asComposeImageBitmap())
                } else {
                    (0 until bitmap.height step SLICE).map { top ->
                        Bitmap().also { part ->
                            bitmap.extractSubset(part, IRect.makeLTRB(0, top, bitmap.width, minOf(top + SLICE, bitmap.height)))
                        }.asComposeImageBitmap()
                    }
                }
                state.full = bitmap.asComposeImageBitmap()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            state.error = e.message ?: e.javaClass.simpleName
        }
    }
    return state
}

@Composable
private fun PagePlaceholder(state: PageState, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        val error = state.error
        if (error == null) {
            CircularProgressIndicator()
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Couldn't load this page: $error", color = Color.White)
                TextButton({ state.retry++ }, interactionSource = remember { MutableInteractionSource() }) { Text("Retry") }
            }
        }
    }
}

@Composable
private fun TranslationBar(translator: ChapterTranslator, modifier: Modifier) {
    val status by translator.status.collectAsState()
    var hidden by remember(translator) { mutableStateOf(false) }
    LaunchedEffect(status.finished, status.failed) {
        hidden = false
        // A bar with failed pages stays up so its Retry button can be used.
        if (status.finished && status.failed == 0) {
            delay(4000)
            hidden = true
        }
    }
    if (hidden || (!status.running && !status.finished)) return
    val percent = (status.fraction * 100).roundToInt()
    val text = when {
        status.total == 0 -> "Getting pages to translate…"
        status.finished && status.failed == 0 -> "Chapter translated · 100%"
        status.finished -> "Done · ${status.failed} page(s) couldn't be translated"
        else -> buildString {
            append("Translating ${status.done}/${status.total} · $percent%")
            append(status.etaMs?.let { " · about ${formatEta(it)} left" } ?: " · estimating time…")
        }
    }
    Surface(
        modifier.widthIn(max = 420.dp).padding(horizontal = 16.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        tonalElevation = 3.dp,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(TranslateIcon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge)
                if (status.finished && status.failed > 0) {
                    TextButton({ translator.retryFailed() }) { Text("Retry") }
                    TextButton({ hidden = true }) { Text("Hide") }
                }
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { status.fraction },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            status.note?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FixTranslationSheet(index: Int, translator: ChapterTranslator, seriesId: Long, target: String, onDismiss: () -> Unit) {
    var lines by remember(index) { mutableStateOf<List<PageLine>?>(null) }
    var loaded by remember(index) { mutableStateOf(false) }
    val edits = remember(index) { mutableStateMapOf<Int, String>() }
    LaunchedEffect(index) {
        lines = translator.lines(index)
        loaded = true
    }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Fix page ${index + 1}", style = MaterialTheme.typography.titleLarge)
            val list = lines
            when {
                !loaded -> CircularProgressIndicator(Modifier.padding(16.dp))
                list.isNullOrEmpty() -> Text(
                    "This page has no translated text yet. Wait for it to be translated, or it may have no text.",
                    Modifier.padding(vertical = 12.dp),
                )
                else -> {
                    Text(
                        "Change any line, then save. The page is drawn again, and the same line gets your fix on every page of this series.",
                        Modifier.padding(vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    list.forEachIndexed { i, line ->
                        Text(line.original, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelMedium)
                        OutlinedTextField(edits[i] ?: line.translation, { edits[i] = it }, Modifier.fillMaxWidth())
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        OutlinedButton({
                            translator.retranslate(index)
                            onDismiss()
                        }) { Text("Translate again") }
                        Button({
                            val fixes = edits.filter { (i, text) -> text.isNotBlank() && text != list[i].translation }
                                .map { (i, text) -> list[i].original to text.trim() }.toMap()
                            Rawi.scope.launch(Dispatchers.IO) {
                                Corrections.save(seriesId, target, fixes)
                                translator.retranslate(index)
                            }
                            onDismiss()
                        }) { Text("Save") }
                    }
                }
            }
        }
    }
}
