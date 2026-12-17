package io.github.zolexx.rawi.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.ReadingMode
import io.github.zolexx.rawi.data.Tracking
import io.github.zolexx.rawi.reader.ChapterLoader
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.LocalToggleFullScreen
import io.github.zolexx.rawi.ui.Message
import io.github.zolexx.rawi.ui.Screen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import androidx.compose.foundation.gestures.detectTapGestures

/** Reading time counts between page turns, up to this long, so a reader left open doesn't count. */
private const val IDLE_CAP_MS = 120_000L

/** Tall webtoon pages are cut into pieces this tall; graphics cards can't draw much taller images. */
private const val SLICE = 4096

@OptIn(ExperimentalMaterial3Api::class)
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
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun openChapter(index: Int) {
        chapterIndex = index
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { e ->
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
                loader, pages, current, turns,
                hasNext = hasNext,
                onPage = { current = it },
                onEnd = { finished = true },
                onNext = { openChapter(chapterIndex - 1) },
                onTap = { menu = !menu },
            )
            else -> PagedReader(
                loader, pages, current, turns,
                rtl = mode == ReadingMode.PAGED_RTL,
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
        if (pages != null && pages > 0) {
            AnimatedVisibility(menu, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.95f), shape = MaterialTheme.shapes.large, modifier = Modifier.padding(16.dp).width(560.dp)) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${current + 1} / $pages", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.width(12.dp))
                        if (pages > 1) {
                            Slider(
                                value = current.toFloat(),
                                onValueChange = { current = it.toInt().coerceIn(0, pages - 1) },
                                valueRange = 0f..(pages - 1).toFloat(),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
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
        }
    }
}

@Composable
private fun WebtoonReader(
    loader: ChapterLoader,
    count: Int,
    start: Int,
    turns: MutableSharedFlow<Int>,
    hasNext: Boolean,
    onPage: (Int) -> Unit,
    onEnd: () -> Unit,
    onNext: () -> Unit,
    onTap: () -> Unit,
) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = start.coerceIn(0, count - 1))
    val width by Rawi.settings.pageWidth.state.collectAsState()
    val first by remember { derivedStateOf { list.firstVisibleItemIndex } }
    val atEnd by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.any { it.index == count } } }
    LaunchedEffect(first) { onPage(first.coerceAtMost(count - 1)) }
    LaunchedEffect(atEnd) { if (atEnd) onEnd() }
    LaunchedEffect(list) {
        turns.collect { step -> list.animateScrollBy(step * list.layoutInfo.viewportSize.height * 0.85f) }
    }
    // The slider jumps here; scrolling itself also reports the page, so only jump when far off.
    LaunchedEffect(start) { if (kotlin.math.abs(start - list.firstVisibleItemIndex) > 1) list.scrollToItem(start) }
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onTap() } }, contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.fillMaxHeight().width(maxWidth * width.fraction), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
            items(count) { index -> WebtoonPage(loader, index) }
            item {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("End of chapter", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    if (hasNext) Button(onNext) { Text("Next chapter") } else Text("This is the latest chapter", color = Color.White.copy(alpha = 0.7f))
                }
            }
        }
    }
}

@Composable
private fun WebtoonPage(loader: ChapterLoader, index: Int) {
    val state = rememberPage(loader, index)
    val slices = state.slices
    when {
        slices != null -> Column {
            slices.forEach { slice ->
                Image(slice, null, Modifier.fillMaxWidth().aspectRatio(slice.width.toFloat() / slice.height), contentScale = ContentScale.FillWidth)
            }
        }
        else -> PagePlaceholder(state, Modifier.fillMaxWidth().height(900.dp))
    }
}

@Composable
private fun PagedReader(
    loader: ChapterLoader,
    count: Int,
    current: Int,
    turns: MutableSharedFlow<Int>,
    rtl: Boolean,
    onPage: (Int) -> Unit,
    onPastEnd: () -> Unit,
    onTap: () -> Unit,
) {
    val page = current.coerceIn(0, count - 1)
    fun go(step: Int) {
        val next = page + step
        when {
            next >= count -> onPastEnd()
            next >= 0 -> onPage(next)
        }
    }
    LaunchedEffect(turns, page, count) { turns.collect { go(it) } }
    // The next pages download while this one is read.
    LaunchedEffect(page) {
        for (i in page + 1..minOf(page + 2, count - 1)) launch { runCatching { loader.bytes(i) } }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().pointerInput(page, rtl) {
            detectTapGestures { offset ->
                val third = size.width / 3f
                when {
                    offset.x < third -> go(if (rtl) 1 else -1)
                    offset.x > third * 2 -> go(if (rtl) -1 else 1)
                    else -> onTap()
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        val state = rememberPage(loader, page)
        val full = state.full
        if (full != null) {
            Image(full, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else {
            PagePlaceholder(state, Modifier.fillMaxSize())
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
private fun rememberPage(loader: ChapterLoader, index: Int): PageState {
    val state = remember(loader, index) { PageState() }
    LaunchedEffect(loader, index, state.retry) {
        state.error = null
        try {
            val bytes = loader.bytes(index)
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
