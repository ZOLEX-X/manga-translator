package io.github.zolexx.rawi.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import eu.kanade.tachiyomi.source.ConfigurableSource
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.ui.CoverSizeControl
import io.github.zolexx.rawi.data.MangaRef
import io.github.zolexx.rawi.ui.FilterIcon
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.MangaCard
import io.github.zolexx.rawi.ui.Message
import io.github.zolexx.rawi.ui.Screen
import io.github.zolexx.rawi.ui.rememberScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.zolexx.rawi.ui.ScrollBox

private enum class Listing { POPULAR, LATEST, SEARCH }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceScreen(sourceId: Long, initialQuery: String? = null) {
    // Redraws the "In library" marks after a series is saved or removed.
    Rawi.library.state.collectAsState().value
    val nav = LocalNav.current
    val source = Rawi.extensions.source(sourceId)
    if (source == null) {
        Message("This source isn't installed", action = "Back" to { nav.pop() })
        return
    }
    val scope = rememberCoroutineScope()
    var listing by rememberScreen("listing") { mutableStateOf(if (initialQuery.isNullOrBlank()) Listing.POPULAR else Listing.SEARCH) }
    var query by rememberScreen("query") { mutableStateOf(initialQuery.orEmpty()) }
    val items = rememberScreen("items") { mutableStateListOf<SManga>() }
    var page by rememberScreen("page") { mutableStateOf(0) }
    var hasNext by rememberScreen("hasNext") { mutableStateOf(true) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val grid = rememberScreen("grid") { LazyGridState() }
    fun freshFilters() = runCatching { source.getFilterList() }.getOrElse { FilterList() }
    var filters by rememberScreen("filters") { mutableStateOf(freshFilters()) }
    var filtering by remember { mutableStateOf(false) }

    fun loadMore() {
        if (loading || !hasNext) return
        loading = true
        error = null
        val next = page + 1
        job = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    when (listing) {
                        Listing.POPULAR -> source.getPopularManga(next)
                        Listing.LATEST -> source.getLatestUpdates(next)
                        Listing.SEARCH -> source.getSearchManga(next, query, filters)
                    }
                }
                val known = items.map { it.url }.toSet()
                items += result.mangas.filter { it.url !in known }
                page = next
                hasNext = result.hasNextPage && result.mangas.isNotEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                loading = false
            }
        }
    }

    fun restart(to: Listing) {
        job?.cancel()
        listing = to
        items.clear()
        page = 0
        hasNext = true
        loading = false
        loadMore()
    }

    LaunchedEffect(Unit) { if (items.isEmpty()) loadMore() }
    val nearEnd by remember {
        derivedStateOf { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 >= items.size - 6 }
    }
    LaunchedEffect(nearEnd, items.size) { if (nearEnd && items.isNotEmpty()) loadMore() }

    val coverSize by Rawi.settings.coverSize.state.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(source.name) },
                navigationIcon = { IconButton({ nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    CoverSizeControl()
                    if (source is ConfigurableSource) {
                        IconButton({ nav.push(Screen.SourceSettings(source.id)) }) { Icon(Icons.Default.Settings, "Source settings") }
                    }
                    (source as? HttpSource)?.let { http ->
                        TextButton({ nav.push(Screen.Web(http.baseUrl)) }) { Text("WebView") }
                    }
                },
            )
        },
    ) { padding ->
        ScrollBox(grid) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(coverSize.dp),
                state = grid,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = padding.calculateTopPadding(), bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        OutlinedTextField(
                            query, { query = it },
                            Modifier.fillMaxWidth(),
                            placeholder = { Text("Search ${source.name}") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) restart(Listing.SEARCH) }),
                        )
                        androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(listing == Listing.POPULAR, { restart(Listing.POPULAR) }, label = { Text("Popular") })
                            if (source.supportsLatest) {
                                FilterChip(listing == Listing.LATEST, { restart(Listing.LATEST) }, label = { Text("Latest") })
                            }
                            if (listing == Listing.SEARCH) FilterChip(true, {}, label = { Text("Search") })
                            FilterChip(
                                false, { filtering = true },
                                label = { Text("Filters") },
                                leadingIcon = { Icon(FilterIcon, null, Modifier.size(18.dp)) },
                            )
                        }
                    }
                }
                itemsIndexed(items, key = { _, m -> m.url }) { _, manga ->
                    val ref = MangaRef(source.id, manga.url, manga.title, manga.thumbnail_url)
                    MangaCard(
                        manga.title, manga.thumbnail_url, source,
                        modifier = Modifier.clickable { nav.push(Screen.Manga(ref)) },
                        badge = if (Rawi.library.isSaved(ref)) "In library" else null,
                    )
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        when {
                            loading -> CircularProgressIndicator()
                            error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Couldn't load: $error")
                                TextButton({ loadMore() }) { Text("Retry") }
                                (source as? HttpSource)?.let { http ->
                                    Text("If the site shows a check page, open it in WebView, pass it, then retry.")
                                    TextButton({ nav.push(Screen.Web(http.baseUrl)) }) { Text("Open in WebView") }
                                }
                            }
                            items.isEmpty() && !hasNext -> Text("Nothing found")
                        }
                    }
                }
            }
        }
    }
    if (filtering) {
        FilterSheet(
            filters,
            onReset = { filters = freshFilters() },
            onApply = {
                filtering = false
                restart(Listing.SEARCH)
            },
            onDismiss = { filtering = false },
        )
    }
}
