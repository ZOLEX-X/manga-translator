package io.github.zolexx.rawi.ui.screens

import android.app.Activity
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconToggleButton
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import eu.kanade.tachiyomi.source.model.Page
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.PAGE_SIZES
import io.github.zolexx.rawi.data.Pref
import io.github.zolexx.rawi.data.ReadingMode
import io.github.zolexx.rawi.data.Tracking
import io.github.zolexx.rawi.reader.ChapterLoader
import io.github.zolexx.rawi.reader.ImageSlices
import io.github.zolexx.rawi.reader.Panel
import io.github.zolexx.rawi.reader.Panels
import io.github.zolexx.rawi.translate.AiProvider
import io.github.zolexx.rawi.translate.BubbleFont
import io.github.zolexx.rawi.translate.ChapterTranslator
import io.github.zolexx.rawi.translate.Corrections
import io.github.zolexx.rawi.translate.PageLine
import io.github.zolexx.rawi.translate.SpeechException
import io.github.zolexx.rawi.translate.TranslateConfig
import io.github.zolexx.rawi.translate.TranslateEngine
import io.github.zolexx.rawi.translate.TranslateIcon
import io.github.zolexx.rawi.translate.TranslateSource
import io.github.zolexx.rawi.translate.TranslateTarget
import io.github.zolexx.rawi.translate.readAloud
import io.github.zolexx.rawi.ui.CompareIcon
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.Message
import io.github.zolexx.rawi.ui.PageTurn
import io.github.zolexx.rawi.ui.Screen
import io.github.zolexx.rawi.ui.VolumeIcon
import io.github.zolexx.rawi.ui.bookOrder
import io.github.zolexx.rawi.ui.bookPage
import io.github.zolexx.rawi.ui.formatEta
import io.github.zolexx.rawi.ui.sharpen
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ReaderScreen(screen: Screen.Reader) {
    val nav = LocalNav.current
    val source = Rawi.extensions.source(screen.ref.sourceId)
    if (source == null) {
        Message("This source isn't installed", action = "Back" to { nav.pop() })
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var chapterIndex by remember { mutableIntStateOf(screen.index) }
    val chapter = screen.chapters[chapterIndex]
    val savedPages = remember(chapterIndex) { Rawi.downloads.pageFiles(screen.ref, chapter.url) }
    val savedTranslated = savedPages != null && Rawi.downloads.info(screen.ref, chapter.url)?.translatedTo != null
    val loader = remember(chapterIndex) { ChapterLoader(source, chapter, scope, savedPages) }
    var pages by remember(chapterIndex) { mutableStateOf<List<Page>?>(null) }
    var error by remember(chapterIndex) { mutableStateOf<String?>(null) }
    var attempt by remember(chapterIndex) { mutableIntStateOf(0) }
    var current by remember(chapterIndex) { mutableIntStateOf(if (chapterIndex == screen.index) screen.page else 0) }
    var menu by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    var finished by remember(chapterIndex) { mutableStateOf(false) }
    var seek by remember(chapterIndex) { mutableStateOf<Int?>(null) }
    var fixing by remember { mutableStateOf<Int?>(null) }
    var autoScroll by remember { mutableStateOf(false) }
    // Compare: the original pages for a moment, or each original next to its translation.
    var showOriginal by remember { mutableStateOf(false) }
    val sideBySide by Rawi.settings.compareSideBySide.state.collectAsState()
    val panelByPanel by Rawi.settings.panelByPanel.state.collectAsState()
    val book by Rawi.settings.bookTurn.state.collectAsState()
    var panelLabel by remember(chapterIndex) { mutableStateOf<String?>(null) }
    var reading by remember(chapterIndex) { mutableStateOf(false) }
    var readingPage by remember { mutableIntStateOf(0) }
    val mode by Rawi.settings.readingMode.state.collectAsState()
    val dim by Rawi.settings.dim.state.collectAsState()
    val warm by Rawi.settings.warmFilter.state.collectAsState()
    val volumeKeys by Rawi.settings.volumeKeys.state.collectAsState()
    // Page turns asked for by the volume buttons: +1 next, -1 previous.
    val turns = remember { MutableSharedFlow<Int>(extraBufferCapacity = 4) }
    // Where each page sits on screen, to tell which page a long-press was on.
    val pageBounds = remember(chapterIndex) { mutableMapOf<Int, Rect>() }
    var readerOrigin by remember { mutableStateOf(Offset.Zero) }
    val focus = remember { FocusRequester() }

    // Every translation setting is part of the key, so changing one in settings restarts translation.
    val translateOn by Rawi.settings.translateOn.state.collectAsState()
    val engine by Rawi.settings.translateEngine.state.collectAsState()
    val target by Rawi.settings.translateTarget.state.collectAsState()
    val sourceLang by Rawi.settings.translateSource.state.collectAsState()
    val provider by Rawi.settings.aiProvider.state.collectAsState()
    val font by Rawi.settings.bubbleFont.state.collectAsState()
    val sfx by Rawi.settings.translateSfx.state.collectAsState()
    val translator = remember(chapterIndex, translateOn, engine, target, sourceLang, provider, font, sfx) {
        // A chapter saved translated is already done.
        if (!translateOn || savedTranslated) null else ChapterTranslator(
            context, scope, loader, TranslateConfig.current(screen.ref.seriesId, source.lang),
        )
    }
    DisposableEffect(translator) {
        translator?.focus = current
        translator?.start()
        onDispose { translator?.stop() }
    }

    LaunchedEffect(chapterIndex, attempt) {
        error = null
        try {
            pages = loader.pages()
            if (pages!!.isEmpty()) error = "This chapter has no pages"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.message ?: e.javaClass.simpleName
        }
    }
    // Reading time counts the gaps between page turns, at most 2 minutes each, so a phone left open doesn't count.
    val clock = remember { longArrayOf(System.currentTimeMillis()) }
    fun activeMs(): Long {
        val now = System.currentTimeMillis()
        return (now - clock[0]).coerceIn(0, IDLE_CAP_MS).also { clock[0] = now }
    }
    var lastPage by remember(chapterIndex) { mutableIntStateOf(-1) }
    val tracked = remember(chapterIndex) { booleanArrayOf(false) }
    LaunchedEffect(current, pages, finished) {
        translator?.focus = current
        val count = pages?.size ?: return@LaunchedEffect
        val turned = if (lastPage != -1 && lastPage != current) 1 else 0
        lastPage = current
        val readMs = activeMs()
        val done = finished || current >= count - 1
        withContext(Dispatchers.IO) {
            Rawi.library.saveProgress(
                screen.ref, chapter.url, chapter.name, current,
                finished = done,
                readMs = readMs,
                pagesRead = turned,
            )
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
    ImmersiveMode(!menu)
    val keepScreenOn by Rawi.settings.keepScreenOn.state.collectAsState()
    val view = LocalView.current
    DisposableEffect(keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    val hasNext = chapterIndex > 0
    val hasPrev = chapterIndex < screen.chapters.lastIndex
    fun goNext() { if (hasNext) chapterIndex-- }
    fun goPrev() { if (hasPrev) chapterIndex++ }

    // Page size, kept per series: below 1 the pages narrow, above 1 they zoom in.
    val sizePref = remember(screen.ref.seriesId) { Rawi.settings.pageSize(screen.ref.seriesId) }
    val savedSize by sizePref.state.collectAsState()
    var scale by remember { mutableFloatStateOf(savedSize) }
    LaunchedEffect(savedSize) { scale = savedSize }
    var offset by remember { mutableStateOf(Offset.Zero) }
    // Key events reach the reader only while it has focus; sheets and dialogs take it away.
    LaunchedEffect(sheet, fixing) { if (!sheet && fixing == null) runCatching { focus.requestFocus() } }
    LaunchedEffect(menu) { if (menu) autoScroll = false }
    LaunchedEffect(reading, translator) {
        if (!reading) return@LaunchedEffect
        val count = pages?.size
        when {
            translator == null || count == null -> {
                val why = if (savedTranslated) "Read aloud works on chapters translated while you read" else "Turn on Translate pages to read aloud"
                Toast.makeText(context, why, Toast.LENGTH_LONG).show()
            }
            else -> try {
                autoScroll = false
                readAloud(translator, current, count) { page ->
                    readingPage = page
                    if (page != current) seek = page
                }
            } catch (e: SpeechException) {
                Toast.makeText(context, e.message, Toast.LENGTH_LONG).show()
            }
        }
        reading = false
    }
    val pageMode = if (translator == null) PageMode.SINGLE else if (showOriginal) PageMode.ORIGINAL else if (sideBySide) PageMode.BOTH else PageMode.SINGLE
    // Panel by panel: page modes only, one page at a time. Taps on the sides then step through panels.
    val panels = panelByPanel && mode != ReadingMode.WEBTOON && pageMode != PageMode.BOTH

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onGloballyPositioned { readerOrigin = it.positionInRoot() }
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { event ->
                val step = when (event.key) {
                    Key.VolumeDown -> 1
                    Key.VolumeUp -> -1
                    else -> 0
                }
                if (!volumeKeys || step == 0) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) turns.tryEmit(step)
                true
            }
            .pointerInput(translator, panels, mode) {
                detectTapGestures(
                    onTap = { at ->
                        val third = size.width / 3f
                        val rtl = mode == ReadingMode.PAGED_RTL
                        when {
                            !panels || at.x in third..third * 2 -> menu = !menu
                            at.x < third -> turns.tryEmit(if (rtl) 1 else -1)
                            else -> turns.tryEmit(if (rtl) -1 else 1)
                        }
                    },
                    onLongPress = { at ->
                        val point = at + readerOrigin
                        if (translator != null) fixing = pageBounds.entries.firstOrNull { it.value.contains(point) }?.key ?: current
                    },
                    onDoubleTap = {
                        if (scale != 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2f
                        }
                        sizePref.set(scale)
                    },
                )
            }
            .pointerInput(Unit) {
                // Two fingers zoom; when zoomed, one finger also pans sideways. Vertical drags
                // stay with the list so scrolling still works.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers >= 2) {
                            scale = (scale * event.calculateZoom()).coerceIn(PAGE_SIZES)
                            event.changes.forEach { it.consume() }
                        }
                        if (scale > 1f) {
                            val maxX = size.width * (scale - 1f) / 2f
                            offset = Offset((offset.x + event.calculatePan().x).coerceIn(-maxX, maxX), 0f)
                        } else {
                            offset = Offset.Zero
                        }
                    } while (event.changes.any { it.pressed })
                    if (scale != savedSize) sizePref.set(scale)
                }
            },
    ) {
        val list = pages
        Box(
            Modifier.fillMaxHeight().fillMaxWidth(scale.coerceAtMost(1f)).align(Alignment.Center).graphicsLayer {
                scaleX = scale.coerceAtLeast(1f)
                scaleY = scale.coerceAtLeast(1f)
                translationX = offset.x
            },
        ) {
            when {
                error != null -> Message(
                    "Couldn't open this chapter",
                    error,
                    action = "Retry" to { attempt++ },
                    secondAction = "Back" to { nav.pop() },
                )
                list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                mode == ReadingMode.WEBTOON -> WebtoonReader(
                    list.size, loader, translator, pageMode, current, seek, turns, pageBounds, autoScroll,
                    onPage = { current = it },
                    onFinished = { finished = true },
                    onScrollEnd = { autoScroll = false },
                    footer = { ChapterEnd(hasNext, hasPrev, ::goNext, ::goPrev) },
                )
                panels -> PanelReader(
                    list.size, loader, translator, pageMode, current, seek, turns, rtl = mode == ReadingMode.PAGED_RTL, book = book,
                    onPanel = { panelLabel = it },
                    onPage = { current = it },
                    onFinished = { finished = true },
                    footer = { ChapterEnd(hasNext, hasPrev, ::goNext, ::goPrev) },
                )
                else -> PagedReader(
                    list.size, loader, translator, pageMode, current, seek, turns, pageBounds, rtl = mode == ReadingMode.PAGED_RTL, book = book,
                    onPage = { current = it },
                    onFinished = { finished = true },
                    footer = { ChapterEnd(hasNext, hasPrev, ::goNext, ::goPrev) },
                )
            }
        }
        if (dim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
        if (warm) Box(Modifier.fillMaxSize().background(Color(0x33FF8A00)))

        translator?.let { t ->
            TranslationBar(t, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = if (menu) 64.dp else 8.dp))
        }
        if (reading) {
            Surface(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (menu) 72.dp else 16.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
            ) {
                Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(VolumeIcon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("Reading page ${readingPage + 1} aloud", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelLarge)
                    TextButton({ reading = false }) { Text("Stop") }
                }
            }
        }

        AnimatedVisibility(menu, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
            TopMenu(
                title = screen.ref.title,
                subtitle = chapter.name + (list?.let { "  ·  ${current + 1} / ${it.size}" } ?: "") +
                    (panelLabel?.takeIf { panels }?.let { "  ·  $it" } ?: "") +
                    if (savedPages != null) "  ·  saved" else "",
                translateOn = translateOn,
                onBack = { nav.pop() },
                onSettings = { sheet = true },
                compare = if (translator != null) pageMode else null,
                onCompare = { picked ->
                    showOriginal = picked == PageMode.ORIGINAL
                    if (picked != PageMode.ORIGINAL) Rawi.settings.compareSideBySide.set(picked == PageMode.BOTH)
                },
                reading = reading,
                onReadAloud = { reading = !reading },
            )
        }
        AnimatedVisibility(menu && list != null, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            BottomMenu(
                page = current,
                count = list?.size ?: 1,
                hasNext = hasNext,
                hasPrev = hasPrev,
                onSeek = { seek = it },
                onNext = ::goNext,
                onPrev = ::goPrev,
                onAutoScroll = if (mode == ReadingMode.WEBTOON) {
                    {
                        autoScroll = true
                        menu = false
                    }
                } else {
                    null
                },
            )
        }
    }
    if (sheet) ReaderSettingsSheet(sizePref) { sheet = false }
    val fixPage = fixing
    if (fixPage != null && translator != null) {
        FixTranslationSheet(fixPage, translator, screen.ref.seriesId, target.code) { fixing = null }
    }
}

@Composable
private fun ImmersiveMode(hide: Boolean) {
    val activity = LocalContext.current as? Activity ?: return
    DisposableEffect(hide) {
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hide) controller.hide(WindowInsetsCompat.Type.systemBars()) else controller.show(WindowInsetsCompat.Type.systemBars())
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

@Composable
private fun WebtoonReader(
    count: Int,
    loader: ChapterLoader,
    translator: ChapterTranslator?,
    view: PageMode,
    start: Int,
    seek: Int?,
    turns: SharedFlow<Int>,
    pageBounds: MutableMap<Int, Rect>,
    autoScroll: Boolean,
    onPage: (Int) -> Unit,
    onFinished: () -> Unit,
    onScrollEnd: () -> Unit,
    footer: @Composable () -> Unit,
) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = start.coerceIn(0, count - 1))
    LaunchedEffect(seek) { seek?.let { state.scrollToItem(it.coerceIn(0, count - 1)) } }
    // A volume press moves most of a screen, keeping a strip of the last view for context.
    LaunchedEffect(state) {
        turns.collect { step -> state.animateScrollBy(step * state.layoutInfo.viewportSize.height * 0.85f) }
    }
    val speed by Rawi.settings.autoScrollSpeed.state.collectAsState()
    val density = LocalDensity.current.density
    LaunchedEffect(autoScroll, speed) {
        if (!autoScroll) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val moved = state.scrollBy(speed * density * (now - last) / 1_000_000_000f)
            last = now
            if (moved == 0f && !state.canScrollForward) {
                onScrollEnd()
                break
            }
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.firstVisibleItemIndex }.collect { if (it < count) onPage(it) }
    }
    // The chapter counts as read once its end footer scrolls into view.
    LaunchedEffect(state) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.any { it.index == count } }.collect { if (it) onFinished() }
    }
    LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
        items(count, key = { it }) { index -> ComparePages(index, loader, translator, pageBounds, view) }
        item { footer() }
    }
}

@Composable
private fun PagedReader(
    count: Int,
    loader: ChapterLoader,
    translator: ChapterTranslator?,
    view: PageMode,
    start: Int,
    seek: Int?,
    turns: SharedFlow<Int>,
    pageBounds: MutableMap<Int, Rect>,
    rtl: Boolean,
    book: Boolean,
    onPage: (Int) -> Unit,
    onFinished: () -> Unit,
    footer: @Composable () -> Unit,
) {
    val state = rememberPagerState(initialPage = start.coerceIn(0, count - 1)) { count + 1 }
    LaunchedEffect(seek) { seek?.let { state.scrollToPage(it.coerceIn(0, count - 1)) } }
    LaunchedEffect(state) {
        turns.collect { step -> state.animateScrollToPage((state.currentPage + step).coerceIn(0, count)) }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.currentPage }.collect {
            if (it < count) onPage(it)
            if (it >= count - 1) onFinished()
        }
    }
    HorizontalPager(state, Modifier.fillMaxSize(), reverseLayout = rtl, beyondViewportPageCount = 1) { index ->
        // Book turns: the pages stay stacked and the one on top turns about its spine as you swipe.
        val offset = { (state.currentPage - index) + state.currentPageOffsetFraction }
        val turning by remember(index) { derivedStateOf { offset() > 0f } }
        val page = if (book) Modifier.fillMaxSize().bookOrder(turning).bookPage(offset, rtl, inPager = true) else Modifier.fillMaxSize()
        if (index == count) {
            Box(page, contentAlignment = Alignment.Center) { footer() }
        } else {
            Column(
                page.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
            ) {
                ComparePages(index, loader, translator, pageBounds, view)
            }
        }
    }
}

/**
 * One page at a time, zoomed into one panel at a time in reading order: a swipe or a side tap (and the
 * volume buttons) moves to the next panel, then the next page. Pages without clear panels show whole.
 */
@Composable
private fun PanelReader(
    count: Int,
    loader: ChapterLoader,
    translator: ChapterTranslator?,
    view: PageMode,
    start: Int,
    seek: Int?,
    turns: SharedFlow<Int>,
    rtl: Boolean,
    book: Boolean,
    onPanel: (String?) -> Unit,
    onPage: (Int) -> Unit,
    onFinished: () -> Unit,
    footer: @Composable () -> Unit,
) {
    // Pages 0 until count, then the chapter's end at count.
    var page by remember { mutableIntStateOf(start.coerceIn(0, count - 1)) }
    // The slider and read aloud jump here; the seek left from before this reader opened doesn't.
    var seekSeen by remember { mutableStateOf(false) }
    LaunchedEffect(seek) {
        if (seekSeen) seek?.let { page = it.coerceIn(0, count - 1) }
        seekSeen = true
    }
    LaunchedEffect(page) {
        if (page < count) onPage(page)
        if (page >= count - 1) onFinished()
    }
    val found = remember(loader, rtl) { mutableStateMapOf<Int, List<Panel>>() }
    // Going back starts at a page's last panel.
    var backTo by remember { mutableIntStateOf(-1) }
    var panel by remember(page) { mutableIntStateOf(if (backTo == page) Int.MAX_VALUE else 0) }
    val panels = found[page].orEmpty()
    val shown = if (panels.isEmpty()) -1 else panel.coerceIn(0, panels.lastIndex)
    LaunchedEffect(shown, panels.size) { onPanel(if (shown < 0) null else "panel ${shown + 1} of ${panels.size}") }
    DisposableEffect(Unit) { onDispose { onPanel(null) } }
    // A lambda, not a local fun: Compose would keep a reference to a local fun with the page it first saw.
    val go = { step: Int ->
        val list = found[page].orEmpty()
        val nextPanel = if (list.isEmpty()) -1 else panel.coerceIn(0, list.lastIndex) + step
        val next = page + step
        when {
            nextPanel in list.indices -> panel = nextPanel
            next in 0..count -> {
                backTo = if (step < 0) next else -1
                page = next
            }
        }
    }
    val turn by rememberUpdatedState(go)
    LaunchedEffect(turns) { turns.collect { turn(it) } }
    Box(
        Modifier.fillMaxSize().pointerInput(rtl) {
            var dragged = 0f
            detectHorizontalDragGestures(
                onDragStart = { dragged = 0f },
                onDragEnd = { if (abs(dragged) > 80.dp.toPx()) turn(if ((dragged < 0) != rtl) 1 else -1) },
            ) { change, amount ->
                change.consume()
                dragged += amount
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        PageTurn(page, book, rtl, Modifier.fillMaxSize()) { p, turn ->
            Box(turn.fillMaxSize(), contentAlignment = Alignment.Center) {
                // A page turning away shows whole.
                if (p >= count) footer() else PanelPage(p, loader, translator, view, found, if (p == page) shown else -1, rtl)
            }
        }
    }
}

@Composable
private fun PanelPage(
    page: Int,
    loader: ChapterLoader,
    translator: ChapterTranslator?,
    view: PageMode,
    found: MutableMap<Int, List<Panel>>,
    shown: Int,
    rtl: Boolean,
) {
    val panels = found[page].orEmpty()
    val loaded = rememberLoadedPage(page, loader, translator, original = view == PageMode.ORIGINAL)
    val single = (loaded.state as? PageState.Ready)?.slices?.singleOrNull()
    if (single != null && page !in found) {
        LaunchedEffect(single) {
            found[page] = withContext(Dispatchers.Default) {
                val full = single.asAndroidBitmap()
                val w = minOf(full.width, 400)
                val h = (full.height * w / full.width).coerceAtLeast(1)
                val small = Bitmap.createScaledBitmap(full, w, h, false)
                val pixels = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
                if (small !== full) small.recycle()
                Panels.find(w, h, rtl) { x, y -> pixels[y * w + x] }
            }
        }
    }
    if (single != null && shown >= 0) {
        var viewSize by remember { mutableStateOf(IntSize.Zero) }
        val viewW = viewSize.width.toFloat()
        val viewH = viewSize.height.toFloat()
        val fit = if (viewSize == IntSize.Zero) 0f else minOf(viewW / single.width, viewH / single.height)
        val zoom = Panels.zoom(
            panels[shown], (viewW - single.width * fit) / 2, (viewH - single.height * fit) / 2,
            single.width * fit, single.height * fit, viewW, viewH,
        )
        val scale by animateFloatAsState(zoom.scale)
        val x by animateFloatAsState(zoom.x)
        val y by animateFloatAsState(zoom.y)
        val sharpen by Rawi.settings.sharpen.state.collectAsState()
        Image(
            single, null,
            Modifier.fillMaxSize()
                .onSizeChanged { viewSize = it }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = x
                    translationY = y
                }
                .sharpen(single.width, single.height, sharpen.amount),
            contentScale = ContentScale.Fit,
        )
    } else {
        // Still loading, no clear panels, or a tall strip: the whole page, scrolled like the page modes.
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
            PageContent(page, loaded, Modifier.fillMaxWidth())
        }
    }
}

/** How a page shows: as read (translated when ready), the original only, or both side by side. */
private enum class PageMode { SINGLE, ORIGINAL, BOTH }

@Composable
private fun ComparePages(index: Int, loader: ChapterLoader, translator: ChapterTranslator?, pageBounds: MutableMap<Int, Rect>, view: PageMode) {
    if (view == PageMode.BOTH) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            PageView(index, loader, translator, pageBounds, Modifier.weight(1f), original = true, columns = 2)
            PageView(index, loader, translator, pageBounds, Modifier.weight(1f), original = false, columns = 2)
        }
    } else {
        PageView(index, loader, translator, pageBounds, Modifier.fillMaxWidth(), original = view == PageMode.ORIGINAL)
    }
}

private sealed interface PageState {
    data object Loading : PageState
    class Ready(val slices: List<ImageBitmap>, val translated: Boolean) : PageState
    class Failed(val message: String) : PageState
}

@Composable
private fun PageView(
    index: Int,
    loader: ChapterLoader,
    translator: ChapterTranslator?,
    pageBounds: MutableMap<Int, Rect>,
    modifier: Modifier,
    original: Boolean = false,
    columns: Int = 1,
) {
    DisposableEffect(index) { onDispose { pageBounds.remove(index) } }
    val placed = modifier.onGloballyPositioned { pageBounds[index] = it.boundsInRoot() }
    PageContent(index, rememberLoadedPage(index, loader, translator, original, columns), placed)
}

private class LoadedPage {
    var state by mutableStateOf<PageState>(PageState.Loading)
    var retry by mutableIntStateOf(0)
}

/** Page [index] decoded for the screen: its translation once ready, unless [original]. */
@Composable
private fun rememberLoadedPage(index: Int, loader: ChapterLoader, translator: ChapterTranslator?, original: Boolean, columns: Int = 1): LoadedPage {
    val page = remember(index) { LoadedPage() }
    val ready by (translator?.ready ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyMap<Int, String>()) })
        .collectAsState()
    val key = if (original) null else ready[index]
    val width = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() } / columns

    // The old image stays on screen until the new one is decoded, so swapping in a translation doesn't flash.
    LaunchedEffect(index, key, page.retry) {
        page.state = try {
            val translated = if (key != null) translator?.image(index) else null
            val bytes = translated ?: loader.bytes(index)
            PageState.Ready(withContext(Dispatchers.Default) { ImageSlices.decode(bytes, width) }, translated != null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            PageState.Failed(e.message ?: e.javaClass.simpleName)
        }
    }
    return page
}

@Composable
private fun PageContent(index: Int, page: LoadedPage, placed: Modifier) {
    when (val s = page.state) {
        PageState.Loading -> Box(placed.aspectRatio(0.7f), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text("Page ${index + 1}", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(top = 8.dp))
            }
        }
        is PageState.Failed -> Box(placed.aspectRatio(0.7f), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Page ${index + 1} didn't load", color = Color.White)
                Text(s.message, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
                TextButton({ page.retry++ }) { Text("Retry") }
            }
        }
        is PageState.Ready -> Column(placed) {
            val sharpen by Rawi.settings.sharpen.state.collectAsState()
            s.slices.forEach { slice ->
                Image(
                    slice, null,
                    Modifier.fillMaxWidth().aspectRatio(slice.width.toFloat() / slice.height).sharpen(slice.width, slice.height, sharpen.amount),
                    contentScale = ContentScale.FillWidth,
                )
            }
        }
    }
}

@Composable
private fun ChapterEnd(hasNext: Boolean, hasPrev: Boolean, onNext: () -> Unit, onPrev: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Default.CheckCircle, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        Text("Chapter finished", color = Color.White, style = MaterialTheme.typography.titleMedium)
        Text("Marked as read", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
        if (hasNext) Button(onNext) { Text("Next chapter") } else Text("No newer chapter", color = Color.White.copy(alpha = 0.7f))
        if (hasPrev) OutlinedButton(onPrev) { Text("Previous chapter") }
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
        status.cooling -> "Phone is warm, resting · $percent%"
        else -> buildString {
            append("Translating ${status.done}/${status.total} · $percent%")
            append(status.etaMs?.let { " · about ${formatEta(it)} left" } ?: " · estimating time…")
        }
    }
    Surface(
        modifier.widthIn(max = 360.dp).padding(horizontal = 16.dp),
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

@Composable
private fun TopMenu(
    title: String,
    subtitle: String,
    translateOn: Boolean,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    compare: PageMode?,
    onCompare: (PageMode) -> Unit,
    reading: Boolean,
    onReadAloud: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FilledIconToggleButton(checked = translateOn, onCheckedChange = { Rawi.settings.translateOn.set(it) }) {
                Icon(TranslateIcon, if (translateOn) "Stop translating" else "Translate")
            }
            if (translateOn) {
                FilledIconToggleButton(checked = reading, onCheckedChange = { onReadAloud() }) {
                    Icon(VolumeIcon, if (reading) "Stop reading aloud" else "Read aloud")
                }
            }
            compare?.let { now ->
                var open by remember { mutableStateOf(false) }
                Box {
                    IconButton({ open = true }) { Icon(CompareIcon, "Compare with the original") }
                    DropdownMenu(open, { open = false }) {
                        listOf(
                            PageMode.SINGLE to "Translation",
                            PageMode.ORIGINAL to "Original",
                            PageMode.BOTH to "Side by side",
                        ).forEach { (mode, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                leadingIcon = { RadioButton(now == mode, null) },
                                onClick = {
                                    onCompare(mode)
                                    open = false
                                },
                            )
                        }
                    }
                }
            }
            IconButton(onSettings) { Icon(Icons.Default.Settings, "Reader settings") }
        }
    }
}

@Composable
private fun BottomMenu(
    page: Int,
    count: Int,
    hasNext: Boolean,
    hasPrev: Boolean,
    onSeek: (Int) -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onAutoScroll: (() -> Unit)?,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f)) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onPrev, enabled = hasPrev) { Icon(Icons.Default.KeyboardArrowLeft, "Previous chapter") }
            Text("${page + 1}", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = page.toFloat(),
                onValueChange = { onSeek(it.roundToInt()) },
                valueRange = 0f..(count - 1).coerceAtLeast(1).toFloat(),
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            Text("$count", style = MaterialTheme.typography.labelMedium)
            onAutoScroll?.let { IconButton(it) { Icon(Icons.Default.PlayArrow, "Auto-scroll (tap the page to stop)") } }
            IconButton(onNext, enabled = hasNext) { Icon(Icons.Default.KeyboardArrowRight, "Next chapter") }
        }
    }
}

/** Translation and reading choices, changeable without leaving the chapter. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderSettingsSheet(pageSize: Pref<Float>, onDismiss: () -> Unit) {
    val s = Rawi.settings
    val on by s.translateOn.state.collectAsState()
    val engine by s.translateEngine.state.collectAsState()
    val keepOn by s.keepScreenOn.state.collectAsState()
    ModalBottomSheet(onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text("Translation", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            SwitchRow("Translate pages", "Off shows the original pages", on) { s.translateOn.set(it) }
            ChoiceRow("Translate into", s.translateTarget, TranslateTarget.entries) { it.label }
            ChoiceRow("Comic language", s.translateSource, TranslateSource.entries) { it.label }
            ChoiceRow("Translator", s.translateEngine, TranslateEngine.entries, { it.note }) { it.label }
            if (engine == TranslateEngine.AI) ChoiceRow("AI service", s.aiProvider, AiProvider.entries) { it.label }
            ChoiceRow("Bubble font", s.bubbleFont, BubbleFont.entries) { it.label }
            val sfx by s.translateSfx.state.collectAsState()
            SwitchRow("Translate sound effects", null, sfx) { s.translateSfx.set(it) }
            val side by s.compareSideBySide.state.collectAsState()
            SwitchRow("Original next to the translation", null, side) { s.compareSideBySide.set(it) }
            Text(
                "Long-press a translated page to fix its lines. Rawi remembers your fixes for this series.",
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Reading", Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge)
            ChoiceRow("Reading mode", s.readingMode, ReadingMode.entries) { it.label }
            val panels by s.panelByPanel.state.collectAsState()
            SwitchRow("Panel by panel", "Page modes: swipe or tap the sides for the next panel", panels) { s.panelByPanel.set(it) }
            val book by s.bookTurn.state.collectAsState()
            SwitchRow("Turn pages like a book", "Page modes: the page turns over instead of sliding", book) { s.bookTurn.set(it) }
            val size by pageSize.state.collectAsState()
            SliderRow("Page size for this series: ${(size * 100).roundToInt()}% (or pinch the page)", size, PAGE_SIZES) { pageSize.set(it) }
            SwitchRow("Keep screen on", null, keepOn) { s.keepScreenOn.set(it) }
            val volume by s.volumeKeys.state.collectAsState()
            SwitchRow("Turn pages with volume buttons", null, volume) { s.volumeKeys.set(it) }
            val dim by s.dim.state.collectAsState()
            SliderRow("Darken pages", dim, 0f..0.8f) { s.dim.set(it) }
            val warm by s.warmFilter.state.collectAsState()
            SwitchRow("Warm night filter", "Less blue light for reading at night", warm) { s.warmFilter.set(it) }
            val speed by s.autoScrollSpeed.state.collectAsState()
            SliderRow("Auto-scroll speed (webtoon, ▶ in the bottom bar)", speed, 20f..300f) { s.autoScrollSpeed.set(it) }
        }
    }
}

@Composable
internal fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Slider(value, onChange, valueRange = range)
    }
}

/** The lines of one translated page, each editable; saved fixes are remembered for the series. */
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
                        OutlinedTextField(
                            edits[i] ?: line.translation,
                            { edits[i] = it },
                            Modifier.fillMaxWidth(),
                        )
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

private const val IDLE_CAP_MS = 120_000L
