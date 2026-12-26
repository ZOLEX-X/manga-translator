package io.github.zolexx.rawi.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.clip
import io.github.zolexx.rawi.data.groupByTitle
import io.github.zolexx.rawi.data.normalizeTitle
import io.github.zolexx.rawi.data.titleMatch
import io.github.zolexx.rawi.ui.Cover
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SManga
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.MangaRef
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.MangaCard
import io.github.zolexx.rawi.ui.PinIcon
import io.github.zolexx.rawi.ui.Screen
import io.github.zolexx.rawi.ui.languageName
import io.github.zolexx.rawi.ui.rememberScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import io.github.zolexx.rawi.ui.ScrollBox
import io.github.zolexx.rawi.ui.SideRow

/** One source's answer to a search across every source. */
private class SourceResult(val source: Source, val pinned: Boolean) {
    var mangas by mutableStateOf<List<SManga>?>(null)
    var error by mutableStateOf<String?>(null)
    val done get() = mangas != null || error != null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSearchScreen(initial: String) {
    // Redraws the "In library" marks after a series is saved or removed.
    Rawi.library.state.collectAsState().value
    val nav = LocalNav.current
    var field by rememberScreen("field") { mutableStateOf(initial) }
    var query by rememberScreen("query") { mutableStateOf(initial) }
    var searched by rememberScreen("searched") { mutableStateOf<String?>(null) }
    var onlyFound by rememberScreen("onlyFound") { mutableStateOf(true) }
    val results = rememberScreen("results") { mutableStateListOf<SourceResult>() }
    val listState = rememberScreen("list") { LazyListState() }
    val focus = remember { FocusRequester() }
    val merged by Rawi.settings.searchMerged.state.collectAsState()

    LaunchedEffect(query) {
        if (query.isBlank()) {
            focus.requestFocus()
            return@LaunchedEffect
        }
        if (searched != query) {
            results.clear()
            results += searchableSources()
            searched = query
        }
        // Searches left unfinished when the screen was left run again on return.
        val gate = Semaphore(MAX_PARALLEL)
        coroutineScope {
            results.filter { !it.done }.forEach { result ->
                launch(Dispatchers.IO) {
                    gate.withPermit {
                        try {
                            result.mangas = withTimeout(TIMEOUT_MS) {
                                result.source.getSearchManga(1, query, result.source.getFilterList()).mangas
                            }
                        } catch (e: TimeoutCancellationException) {
                            result.error = "Took too long"
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            result.error = e.message ?: e.javaClass.simpleName
                        }
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Search all sources") },
                navigationIcon = { IconButton({ nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        val done = results.count { it.done }
        val shown = results
            .filter { !onlyFound || !it.done || !it.mangas.isNullOrEmpty() }
            // Pinned first, then sources that found something, then ones still searching.
            .sortedWith(compareBy({ !it.pinned }, { if (!it.mangas.isNullOrEmpty()) 0 else if (!it.done) 1 else 2 }))
        ScrollBox(listState) {
            LazyColumn(state = listState, contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 24.dp)) {
                item {
                    Column(Modifier.padding(horizontal = 12.dp)) {
                        OutlinedTextField(
                            field, { field = it },
                            Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(focus),
                            placeholder = { Text("Title of a manga, manhwa or manhua") },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { query = field.trim() }),
                        )
                        if (results.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(merged, { Rawi.settings.searchMerged.set(!merged) }, label = { Text("Same series together") })
                                if (!merged) FilterChip(onlyFound, { onlyFound = !onlyFound }, label = { Text("Only sources with results") })
                                Text(
                                    "$done of ${results.size} searched",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (done < results.size) {
                                LinearProgressIndicator(
                                    progress = { done.toFloat() / results.size },
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                )
                            }
                        }
                    }
                }
                if (searched != null && results.isEmpty()) {
                    item {
                        Text(
                            "No sources to search. Install a source in Browse, or pick more languages there.",
                            Modifier.padding(16.dp),
                        )
                    }
                }
                if (results.isNotEmpty() && done == results.size && results.all { it.mangas.isNullOrEmpty() }) {
                    item { Text("No source found \"$query\".", Modifier.padding(16.dp)) }
                }
                if (merged) {
                    // Best matches first, then series more sources have; pinned sources' results come first within a group.
                    val groups = groupByTitle(shown.flatMap { r -> r.mangas.orEmpty().map { r.source to it } }) { it.second.title }
                        .sortedWith(compareBy({ titleMatch(it.first().second.title, query) }, { -it.size }))
                    items(groups, key = { "series:" + normalizeTitle(it.first().second.title) }) { group -> SeriesRow(group) }
                    val failed = results.count { it.error != null }
                    if (failed > 0) {
                        item {
                            Text(
                                "$failed source(s) couldn't search. Turn off \"Same series together\" to see why.",
                                Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    items(shown, key = { it.source.id }) { result -> SourceRow(result, query) }
                }
            }
        }
    }
}

/** One series and every source that has it; tap a source to open the series there. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeriesRow(hits: List<Pair<Source, SManga>>) {
    val nav = LocalNav.current
    val (firstSource, first) = hits.first()
    fun open(source: Source, manga: SManga) = nav.push(Screen.Manga(MangaRef(source.id, manga.url, manga.title, manga.thumbnail_url)))
    Row(
        Modifier.fillMaxWidth().clickable { open(firstSource, first) }.padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(
            hits.firstNotNullOfOrNull { it.second.thumbnail_url } ?: first.thumbnail_url,
            firstSource,
            Modifier.width(72.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(first.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (hits.size == 1) "On 1 source" else "On ${hits.size} sources",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                hits.distinctBy { it.first.id }.forEach { (source, manga) ->
                    AssistChip(
                        onClick = { open(source, manga) },
                        label = { Text("${source.name} · ${languageName(source.lang)}", maxLines = 1) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceRow(result: SourceResult, query: String) {
    val nav = LocalNav.current
    val source = result.source
    Column(Modifier.padding(top = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable { nav.push(Screen.Source(source.id, query)) }.padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (result.pinned) Icon(PinIcon, "Pinned", Modifier.size(16.dp).padding(end = 4.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(source.name, style = MaterialTheme.typography.titleMedium)
                Text(languageName(source.lang), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Open ${source.name}")
        }
        val mangas = result.mangas
        when {
            mangas == null && result.error == null -> Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp))
            }
            result.error != null -> Text(
                "Couldn't search: ${result.error}",
                Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            mangas.isNullOrEmpty() -> Text(
                "No results",
                Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> SideRow(contentPadding = PaddingValues(horizontal = 12.dp), spacing = 10.dp) {
                items(mangas, key = { it.url }) { manga ->
                    val ref = MangaRef(source.id, manga.url, manga.title, manga.thumbnail_url)
                    MangaCard(
                        manga.title, manga.thumbnail_url, source,
                        modifier = Modifier.width(110.dp).clickable { nav.push(Screen.Manga(ref)) },
                        badge = if (Rawi.library.isSaved(ref)) "In library" else null,
                    )
                }
            }
        }
    }
}

/** Sources in the languages picked in Browse, plus every pinned source. */
private fun searchableSources(): List<SourceResult> {
    val chosen = chosenLanguages(Rawi.settings.sourceLangs.get())
    val pinned = pinnedSourceIds(Rawi.settings.pinnedSources.get())
    return Rawi.extensions.allSources
        .filter { it.id in pinned || languageShown(it.lang, chosen) }
        .distinctBy { it.id }
        .sortedBy { it.name.lowercase() }
        .map { SourceResult(it, it.id in pinned) }
}

private const val MAX_PARALLEL = 5
private const val TIMEOUT_MS = 30_000L
