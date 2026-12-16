package io.github.zolexx.rawi.ui.screens

import android.widget.Toast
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.zolexx.rawi.R
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.MangaRef
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.MangaCard
import io.github.zolexx.rawi.ui.Message
import io.github.zolexx.rawi.ui.Screen
import io.github.zolexx.rawi.work.UpdateWorker

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(openBrowse: () -> Unit) {
    val nav = LocalNav.current
    val context = LocalContext.current
    Rawi.library.state.collectAsState().value
    val installed by Rawi.extensions.installed.collectAsState()
    val saved = Rawi.library.saved
    val lists = Rawi.library.lists
    // null is "All".
    var list by rememberSaveable { mutableStateOf<String?>(null) }
    if (list != null && list !in lists) list = null
    var editing by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<MangaRef?>(null) }
    val shown = if (list == null) saved else saved.filter { list in Rawi.library.listsOf(it) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.ic_rawi_mark), null, Modifier.size(28.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Library")
                    }
                },
                actions = {
                    IconButton({
                        UpdateWorker.checkNow(context)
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
            LazyVerticalGrid(
                columns = GridCells.Adaptive(110.dp),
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
    if (editing) ListsEditorDialog { editing = false }
    picking?.let { ListPickerDialog(it) { picking = null } }
}
