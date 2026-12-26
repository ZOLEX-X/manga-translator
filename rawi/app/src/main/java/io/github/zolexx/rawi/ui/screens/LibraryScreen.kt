package io.github.zolexx.rawi.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import io.github.zolexx.rawi.data.LibraryFilter
import io.github.zolexx.rawi.data.LibrarySort
import io.github.zolexx.rawi.data.titleMatch
import io.github.zolexx.rawi.ui.FilterIcon
import io.github.zolexx.rawi.ui.GlobeSearchIcon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.filled.Lock
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.runtime.produceState
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.SManga
import io.github.zolexx.rawi.ui.SideRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.ui.CoverSizeControl
import io.github.zolexx.rawi.data.MangaRef
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.MangaCard
import io.github.zolexx.rawi.ui.Message
import io.github.zolexx.rawi.ui.Screen
import io.github.zolexx.rawi.ui.rawiMark
import io.github.zolexx.rawi.ui.unlockHiddenLists
import io.github.zolexx.rawi.ui.ScrollBox
import androidx.compose.foundation.lazy.grid.rememberLazyGridState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(openBrowse: () -> Unit) {
    val nav = LocalNav.current
    val context = LocalContext.current
    Rawi.library.state.collectAsState().value
    Rawi.settings.adultSources.state.collectAsState().value
    val installed by Rawi.extensions.installed.collectAsState()
    val showHidden by Rawi.library.showHidden.collectAsState()
    val saved = Rawi.library.saved.filterNot(Rawi.library::isHidden)
    val anyHidden = Rawi.library.lists.any(Rawi.library::isListHidden)
    val lists = Rawi.library.lists.filter { showHidden || !Rawi.library.isListHidden(it) }
    // null is "All".
    var list by rememberSaveable { mutableStateOf<String?>(null) }
    if (list != null && list !in lists) list = null
    var editing by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<MangaRef?>(null) }
    var forgetting by remember { mutableStateOf<MangaRef?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val sort by Rawi.settings.librarySort.state.collectAsState()
    val filter by Rawi.settings.libraryFilter.state.collectAsState()
    val popularOn by Rawi.settings.libraryPopular.state.collectAsState()
    var sourceFilter by rememberSaveable { mutableStateOf<Long?>(null) }
    val librarySources = saved.map { it.sourceId }.distinct()
    if (sourceFilter != null && sourceFilter !in librarySources) sourceFilter = null
    val filtering = filter != LibraryFilter.ALL || sourceFilter != null
    val q = query.trim()

    val inList = if (list == null) saved else saved.filter { list in Rawi.library.listsOf(it) }
    val shown = if (q.isNotEmpty()) {
        // Searching looks through the whole library, best matches first.
        saved.map { it to titleMatch(it.title, q) }.filter { it.second < 3 }.sortedBy { it.second }.map { it.first }
    } else {
        sortLibrary(inList.filter { manga -> matches(manga, filter) && (sourceFilter == null || manga.sourceId == sourceFilter) }, sort)
    }

    val coverSize by Rawi.settings.coverSize.state.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (searching) {
                        IconButton({
                            searching = false
                            query = ""
                        }) { Icon(Icons.Default.Close, "Close search") }
                    }
                },
                title = {
                    if (searching) {
                        val focus = remember { FocusRequester() }
                        TextField(
                            query, { query = it },
                            Modifier.fillMaxWidth().focusRequester(focus),
                            placeholder = { Text("Search your library") },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                            ),
                        )
                        LaunchedEffect(Unit) { focus.requestFocus() }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(rawiMark(), null, Modifier.size(28.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Library")
                        }
                    }
                },
                actions = {
                    if (!searching) {
                        CoverSizeControl()
                        if (anyHidden) {
                            IconButton({
                                if (showHidden) Rawi.library.showHidden.value = false else unlockHiddenLists(context)
                            }) {
                                Icon(
                                    Icons.Default.Lock,
                                    if (showHidden) "Hide hidden lists" else "Show hidden lists",
                                    tint = if (showHidden) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                )
                            }
                        }
                        IconButton({ searching = true }) { Icon(Icons.Default.Search, "Search your library") }
                    }
                    IconButton({ nav.push(Screen.GlobalSearch(q)) }) { Icon(GlobeSearchIcon, "Search all sources") }
                    if (!searching) {
                        Box {
                            IconButton({ menu = true }) {
                                Icon(
                                    FilterIcon,
                                    "Sort and filter",
                                    tint = if (filtering) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                )
                            }
                            DropdownMenu(menu, { menu = false }) {
                                MenuHeader("Sort by")
                                LibrarySort.entries.forEach { option ->
                                    CheckItem(option.label, sort == option) { Rawi.settings.librarySort.set(option) }
                                }
                                HorizontalDivider()
                                MenuHeader("Show")
                                LibraryFilter.entries.forEach { option ->
                                    CheckItem(option.label, filter == option) { Rawi.settings.libraryFilter.set(option) }
                                }
                                if (librarySources.size > 1) {
                                    HorizontalDivider()
                                    MenuHeader("Source")
                                    CheckItem("All sources", sourceFilter == null) { sourceFilter = null }
                                    librarySources.forEach { id ->
                                        val name = Rawi.extensions.source(id)?.name ?: "Not installed"
                                        CheckItem(name, sourceFilter == id) { sourceFilter = id }
                                    }
                                }
                                HorizontalDivider()
                                CheckItem("Popular on your sources", popularOn) { Rawi.settings.libraryPopular.set(!popularOn) }
                                DropdownMenuItem(
                                    text = { Text("Edit lists") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, null) },
                                    onClick = {
                                        menu = false
                                        editing = true
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (saved.isEmpty()) {
            Message(
                "Your library is empty",
                "Add an extension repo in Browse, install a source, then tap the heart on a series to keep it here.",
                Modifier.fillMaxSize(),
                action = "Go to Browse" to openBrowse,
            )
            return@Scaffold
        }
        Column(Modifier.padding(top = padding.calculateTopPadding())) {
            if (lists.isNotEmpty() && q.isEmpty()) {
                val tabs = listOf<String?>(null) + lists
                PrimaryScrollableTabRow(selectedTabIndex = tabs.indexOf(list).coerceAtLeast(0), edgePadding = 12.dp) {
                    tabs.forEach { name ->
                        val count = if (name == null) saved.size else saved.count { name in Rawi.library.listsOf(it) }
                        Tab(list == name, onClick = { list = name }, text = { Text("${name ?: "All"} ($count)") })
                    }
                }
            }
            if (shown.isEmpty()) {
                when {
                    q.isNotEmpty() -> Message(
                        "Nothing called “$q” in your library",
                        "Look for it in every source you have installed.",
                        Modifier.fillMaxSize(),
                        action = "Search all sources" to { nav.push(Screen.GlobalSearch(q)) },
                    )
                    filtering && inList.isNotEmpty() -> Message(
                        "Nothing matches this filter",
                        "${filter.label}${sourceFilter?.let { " · " + (Rawi.extensions.source(it)?.name ?: "") }.orEmpty()}",
                        Modifier.fillMaxSize(),
                        action = "Show everything" to {
                            Rawi.settings.libraryFilter.set(LibraryFilter.ALL)
                            sourceFilter = null
                        },
                    )
                    else -> Message(
                        "No series in $list",
                        "Long-press a series in All, or use Lists on its page, to add it here.",
                        Modifier.fillMaxSize(),
                    )
                }
                return@Column
            }
            val libraryGrid = rememberLazyGridState()
            ScrollBox(libraryGrid) {
                LazyVerticalGrid(
                    state = libraryGrid,
                    columns = GridCells.Adaptive(coverSize.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (list == null && q.isEmpty() && !filtering) {
                        val reading = Rawi.library.history().filterNot { Rawi.library.isHidden(it.manga) }.take(CONTINUE_COUNT)
                        if (reading.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "continue") {
                            CoverRow("Continue reading", coverSize) {
                                items(reading, key = { it.manga.key }) { entry ->
                                    MangaCard(
                                        entry.manga.title,
                                        entry.manga.thumbnailUrl,
                                        Rawi.extensions.source(entry.manga.sourceId),
                                        subtitle = entry.progress.chapterName,
                                        modifier = Modifier.width(coverSize.dp)
                                            .onRightClick(entry.manga.key) { forgetting = entry.manga }
                                            .combinedClickable(onLongClick = { forgetting = entry.manga }) { nav.push(Screen.Manga(entry.manga, resume = true)) },
                                    )
                                }
                            }
                        }
                        // Suggestions: what's popular on the sources this library uses most.
                        if (popularOn) {
                            val shownSources = Rawi.extensions.allSources.map { it.id }.toSet()
                            saved.groupingBy { it.sourceId }.eachCount().entries.filter { it.key in shownSources }
                                .sortedByDescending { it.value }.take(2).forEach { (sourceId, _) ->
                                    item(span = { GridItemSpan(maxLineSpan) }, key = "popular-$sourceId") { PopularRow(sourceId, coverSize) }
                                }
                        }
                        item(span = { GridItemSpan(maxLineSpan) }, key = "saved-title") { RowTitle("Your library") }
                    }
                    items(shown, key = { it.key }) { manga ->
                        val source = installed.let { Rawi.extensions.source(manga.sourceId) }
                        MangaCard(
                            manga.title,
                            manga.thumbnailUrl,
                            source,
                            subtitle = Rawi.library.progress(manga)?.chapterName ?: source?.name ?: "Source not installed",
                            modifier = Modifier.onRightClick(manga.key) { picking = manga }
                                .combinedClickable(onLongClick = { picking = manga }) { nav.push(Screen.Manga(manga)) },
                            badge = Rawi.library.unread(manga)?.takeIf { it > 0 }?.toString(),
                        )
                    }
                    if (q.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "search-all") {
                            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                OutlinedButton({ nav.push(Screen.GlobalSearch(q)) }) {
                                    Icon(GlobeSearchIcon, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Search all sources for “$q”")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (editing) ListsEditorDialog { editing = false }
    picking?.let { ListPickerDialog(it) { picking = null } }
    forgetting?.let { manga ->
        AlertDialog(
            onDismissRequest = { forgetting = null },
            title = { Text(manga.title) },
            text = { Text("Take it out of Continue reading? Your place in it is kept.") },
            confirmButton = {
                TextButton({
                    Rawi.library.removeHistory(manga)
                    forgetting = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton({ forgetting = null }) { Text("Cancel") } },
        )
    }
}

private fun matches(manga: MangaRef, filter: LibraryFilter): Boolean = when (filter) {
    LibraryFilter.ALL -> true
    LibraryFilter.UNREAD -> (Rawi.library.unread(manga) ?: 0) > 0
    LibraryFilter.STARTED -> Rawi.library.progress(manga) != null
    LibraryFilter.NOT_STARTED -> Rawi.library.progress(manga) == null
}

private fun sortLibrary(series: List<MangaRef>, sort: LibrarySort): List<MangaRef> = when (sort) {
    // The saved list is newest first already; series saved before add times were kept stay in that order.
    LibrarySort.ADDED -> series.sortedByDescending { Rawi.library.savedAt(it) ?: 0L }
    LibrarySort.TITLE -> series.sortedBy { it.title.lowercase() }
    LibrarySort.LAST_READ -> series.sortedByDescending { Rawi.library.progress(it)?.at ?: 0L }
    LibrarySort.UPDATED -> {
        val latest = Rawi.library.updates.groupBy { it.manga.key }.mapValues { (_, u) -> u.maxOf { it.at } }
        series.sortedByDescending { latest[it.key] ?: 0L }
    }
    LibrarySort.UNREAD -> series.sortedByDescending { Rawi.library.unread(it) ?: 0 }
}

@Composable
private fun MenuHeader(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun CheckItem(text: String, checked: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { if (checked) Icon(Icons.Default.Check, null) else Spacer(Modifier.size(24.dp)) },
        onClick = onClick,
    )
}

/** A right-click (a mouse's second button) does what a long press does. */
private fun Modifier.onRightClick(key: Any, action: () -> Unit) = pointerInput(key) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                event.changes.forEach { it.consume() }
                action()
            }
        }
    }
}

private const val CONTINUE_COUNT = 12

/** Popular series per source, fetched once per run so the Library doesn't load them again on every visit. */
private val popularCache = mutableMapOf<Long, List<SManga>>()

@Composable
private fun RowTitle(text: String) {
    Text(text, Modifier.padding(top = 4.dp, bottom = 2.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun CoverRow(title: String, coverSize: Float, content: LazyListScope.() -> Unit) {
    Column {
        RowTitle(title)
        SideRow(contentPadding = PaddingValues(vertical = 6.dp), spacing = 10.dp, content = content)
    }
}

/** "Popular on <source>": series of a source the library uses, leaving out ones already saved. Hidden if it can't load. */
@Composable
private fun PopularRow(sourceId: Long, coverSize: Float) {
    val nav = LocalNav.current
    val source = Rawi.extensions.source(sourceId) as? CatalogueSource ?: return
    val popular by produceState(popularCache[sourceId], sourceId) {
        if (value == null) value = withContext(Dispatchers.IO) {
            runCatching { source.getPopularManga(1).mangas }.getOrNull()?.also { popularCache[sourceId] = it }
        }
    }
    val savedUrls = Rawi.library.saved.filter { it.sourceId == sourceId }.map { it.url }.toSet()
    val shown = popular.orEmpty().filter { it.url !in savedUrls }.take(POPULAR_COUNT)
    if (shown.isEmpty()) return
    CoverRow("Popular on ${source.name}", coverSize) {
        items(shown, key = { it.url }) { manga ->
            MangaCard(
                manga.title,
                manga.thumbnail_url,
                source,
                modifier = Modifier.width(coverSize.dp).clickable {
                    nav.push(Screen.Manga(MangaRef(sourceId, manga.url, manga.title, manga.thumbnail_url)))
                },
            )
        }
    }
}

private const val POPULAR_COUNT = 15
