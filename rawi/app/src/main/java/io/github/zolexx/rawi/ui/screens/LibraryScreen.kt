package io.github.zolexx.rawi.ui.screens

import android.widget.Toast
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.filled.Lock
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.filled.Refresh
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
import io.github.zolexx.rawi.ui.checkForNewChapters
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
    val shown = if (list == null) saved else saved.filter { list in Rawi.library.listsOf(it) }

    val coverSize by Rawi.settings.coverSize.state.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(rawiMark(), null, Modifier.size(28.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Library")
                    }
                },
                actions = {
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
                    IconButton({
                        checkForNewChapters(context)
                        Toast.makeText(context, "Checking your library for new chapters…", Toast.LENGTH_SHORT).show()
                    }) { Icon(Icons.Default.Refresh, "Check for new chapters") }
                    IconButton({ nav.push(Screen.GlobalSearch()) }) { Icon(Icons.Default.Search, "Search all sources") }
                    IconButton({ editing = true }) { Icon(Icons.AutoMirrored.Filled.List, "Edit lists") }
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
            if (lists.isNotEmpty()) {
                val tabs = listOf<String?>(null) + lists
                PrimaryScrollableTabRow(selectedTabIndex = tabs.indexOf(list).coerceAtLeast(0), edgePadding = 12.dp) {
                    tabs.forEach { name ->
                        val count = if (name == null) saved.size else saved.count { name in Rawi.library.listsOf(it) }
                        Tab(list == name, onClick = { list = name }, text = { Text("${name ?: "All"} ($count)") })
                    }
                }
            }
            if (shown.isEmpty()) {
                Message(
                    "No series in $list",
                    "Long-press a series in All, or use Lists on its page, to add it here.",
                    Modifier.fillMaxSize(),
                )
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
                    items(shown, key = { it.key }) { manga ->
                        val source = installed.let { Rawi.extensions.source(manga.sourceId) }
                        MangaCard(
                            manga.title,
                            manga.thumbnailUrl,
                            source,
                            subtitle = Rawi.library.progress(manga)?.chapterName ?: source?.name ?: "Source not installed",
                            modifier = Modifier.combinedClickable(onLongClick = { picking = manga }) { nav.push(Screen.Manga(manga)) },
                            badge = Rawi.library.unread(manga)?.takeIf { it > 0 }?.toString(),
                        )
                    }
                }
            }
        }
    }
    if (editing) ListsEditorDialog { editing = false }
    picking?.let { ListPickerDialog(it) { picking = null } }
}
