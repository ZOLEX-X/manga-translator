package io.github.zolexx.rawi.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.zolexx.rawi.R
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.MangaCard
import io.github.zolexx.rawi.ui.Message
import io.github.zolexx.rawi.ui.Screen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(openBrowse: () -> Unit) {
    val nav = LocalNav.current
    Rawi.library.state.collectAsState().value
    val installed by Rawi.extensions.installed.collectAsState()
    val saved = Rawi.library.saved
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
        LazyVerticalGrid(
            columns = GridCells.Adaptive(110.dp),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = padding.calculateTopPadding() + 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(saved, key = { it.key }) { manga ->
                val source = installed.let { Rawi.extensions.source(manga.sourceId) }
                MangaCard(
                    manga.title,
                    manga.thumbnailUrl,
                    source,
                    subtitle = Rawi.library.progress(manga)?.chapterName ?: source?.name ?: "Source not installed",
                    modifier = Modifier.clickable { nav.push(Screen.Manga(manga)) },
                    badge = Rawi.library.unread(manga)?.takeIf { it > 0 }?.toString(),
                )
            }
        }
    }
}
