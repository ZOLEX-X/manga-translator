package io.github.zolexx.rawi.ui.screens

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import eu.kanade.tachiyomi.source.model.Page
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.ReadingMode
import io.github.zolexx.rawi.reader.ChapterLoader
import io.github.zolexx.rawi.reader.ImageSlices
import io.github.zolexx.rawi.translate.ChapterTranslator
import io.github.zolexx.rawi.translate.TranslateConfig
import io.github.zolexx.rawi.translate.TranslateIcon
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.Message
import io.github.zolexx.rawi.ui.Screen
import io.github.zolexx.rawi.ui.formatEta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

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
    val loader = remember(chapterIndex) { ChapterLoader(source, chapter, scope) }
    var pages by remember(chapterIndex) { mutableStateOf<List<Page>?>(null) }
    var error by remember(chapterIndex) { mutableStateOf<String?>(null) }
    var attempt by remember(chapterIndex) { mutableIntStateOf(0) }
    var current by remember(chapterIndex) { mutableIntStateOf(if (chapterIndex == screen.index) screen.page else 0) }
    var menu by remember { mutableStateOf(false) }
    var seek by remember(chapterIndex) { mutableStateOf<Int?>(null) }
    val mode by Rawi.settings.readingMode.state.collectAsState()

    // Every translation setting is part of the key, so changing one in settings restarts translation.
    val translateOn by Rawi.settings.translateOn.state.collectAsState()
    val engine by Rawi.settings.translateEngine.state.collectAsState()
    val target by Rawi.settings.translateTarget.state.collectAsState()
    val sourceLang by Rawi.settings.translateSource.state.collectAsState()
    val translator = remember(chapterIndex, translateOn, engine, target, sourceLang) {
        if (!translateOn) null else ChapterTranslator(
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
    LaunchedEffect(current, pages) {
        translator?.focus = current
        val count = pages?.size ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            Rawi.library.saveProgress(screen.ref, chapter.url, chapter.name, current, finished = current >= count - 1)
        }
    }
    ImmersiveMode(!menu)

    val hasNext = chapterIndex > 0
    val hasPrev = chapterIndex < screen.chapters.lastIndex
    fun goNext() { if (hasNext) chapterIndex-- }
    fun goPrev() { if (hasPrev) chapterIndex++ }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { menu = !menu },
                    onDoubleTap = {
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2f
                        }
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
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 4f)
                            event.changes.forEach { it.consume() }
                        }
                        if (scale > 1f) {
                            val maxX = size.width * (scale - 1f) / 2f
                            offset = Offset((offset.x + event.calculatePan().x).coerceIn(-maxX, maxX), 0f)
                        } else {
                            offset = Offset.Zero
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        val list = pages
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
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
                    list.size, loader, translator, current, seek,
                    onPage = { current = it },
                    footer = { ChapterEnd(hasNext, hasPrev, ::goNext, ::goPrev) },
                )
                else -> PagedReader(
                    list.size, loader, translator, current, seek, rtl = mode == ReadingMode.PAGED_RTL,
                    onPage = { current = it },
                    footer = { ChapterEnd(hasNext, hasPrev, ::goNext, ::goPrev) },
                )
            }
        }

        translator?.let { t ->
            TranslationBar(t, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = if (menu) 64.dp else 8.dp))
        }

        AnimatedVisibility(menu, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
            TopMenu(
                title = screen.ref.title,
                subtitle = chapter.name + (list?.let { "  ·  ${current + 1} / ${it.size}" } ?: ""),
                translateOn = translateOn,
                onBack = { nav.pop() },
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
            )
        }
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
    start: Int,
    seek: Int?,
    onPage: (Int) -> Unit,
    footer: @Composable () -> Unit,
) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = start.coerceIn(0, count - 1))
    LaunchedEffect(seek) { seek?.let { state.scrollToItem(it.coerceIn(0, count - 1)) } }
    LaunchedEffect(state) {
        snapshotFlow { state.firstVisibleItemIndex }.collect { if (it < count) onPage(it) }
    }
    LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
        items(count, key = { it }) { index -> PageView(index, loader, translator, Modifier.fillMaxWidth()) }
        item { footer() }
    }
}

@Composable
private fun PagedReader(
    count: Int,
    loader: ChapterLoader,
    translator: ChapterTranslator?,
    start: Int,
    seek: Int?,
    rtl: Boolean,
    onPage: (Int) -> Unit,
    footer: @Composable () -> Unit,
) {
    val state = rememberPagerState(initialPage = start.coerceIn(0, count - 1)) { count + 1 }
    LaunchedEffect(seek) { seek?.let { state.scrollToPage(it.coerceIn(0, count - 1)) } }
    LaunchedEffect(state) {
        snapshotFlow { state.currentPage }.collect { if (it < count) onPage(it) }
    }
    HorizontalPager(state, Modifier.fillMaxSize(), reverseLayout = rtl, beyondViewportPageCount = 1) { index ->
        if (index == count) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { footer() }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
            ) {
                PageView(index, loader, translator, Modifier.fillMaxWidth())
            }
        }
    }
}

private sealed interface PageState {
    data object Loading : PageState
    class Ready(val slices: List<ImageBitmap>, val translated: Boolean) : PageState
    class Failed(val message: String) : PageState
}

@Composable
private fun PageView(index: Int, loader: ChapterLoader, translator: ChapterTranslator?, modifier: Modifier) {
    val ready by (translator?.ready ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyMap<Int, String>()) })
        .collectAsState()
    val key = ready[index]
    var retry by remember { mutableIntStateOf(0) }
    var state by remember(index) { mutableStateOf<PageState>(PageState.Loading) }
    val width = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }

    // The old image stays on screen until the new one is decoded, so swapping in a translation doesn't flash.
    LaunchedEffect(index, key, retry) {
        state = try {
            val translated = if (key != null) translator?.image(index) else null
            val bytes = translated ?: loader.bytes(index)
            PageState.Ready(withContext(Dispatchers.Default) { ImageSlices.decode(bytes, width) }, translated != null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            PageState.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    when (val s = state) {
        PageState.Loading -> Box(modifier.aspectRatio(0.7f), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text("Page ${index + 1}", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(top = 8.dp))
            }
        }
        is PageState.Failed -> Box(modifier.aspectRatio(0.7f), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Page ${index + 1} didn't load", color = Color.White)
                Text(s.message, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
                TextButton({ retry++ }) { Text("Retry") }
            }
        }
        is PageState.Ready -> Column(modifier) {
            s.slices.forEach { slice ->
                Image(
                    slice, null,
                    Modifier.fillMaxWidth().aspectRatio(slice.width.toFloat() / slice.height),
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
        Text("End of chapter", color = Color.White, style = MaterialTheme.typography.titleMedium)
        if (hasNext) Button(onNext) { Text("Next chapter") } else Text("No newer chapter", color = Color.White.copy(alpha = 0.7f))
        if (hasPrev) OutlinedButton(onPrev) { Text("Previous chapter") }
    }
}

@Composable
private fun TranslationBar(translator: ChapterTranslator, modifier: Modifier) {
    val status by translator.status.collectAsState()
    var hidden by remember(translator) { mutableStateOf(false) }
    LaunchedEffect(status.finished) {
        hidden = false
        if (status.finished) {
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
                Text(text, style = MaterialTheme.typography.labelLarge)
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
private fun TopMenu(title: String, subtitle: String, translateOn: Boolean, onBack: () -> Unit) {
    var modeMenu by remember { mutableStateOf(false) }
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
            Box {
                IconButton({ modeMenu = true }) { Icon(Icons.Default.Menu, "Reading mode") }
                DropdownMenu(modeMenu, { modeMenu = false }) {
                    ReadingMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(mode.label) },
                            onClick = {
                                Rawi.settings.readingMode.set(mode)
                                modeMenu = false
                            },
                        )
                    }
                }
            }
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
            IconButton(onNext, enabled = hasNext) { Icon(Icons.Default.KeyboardArrowRight, "Next chapter") }
        }
    }
}
