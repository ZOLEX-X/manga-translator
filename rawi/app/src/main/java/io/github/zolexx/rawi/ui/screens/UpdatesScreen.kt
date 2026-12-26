package io.github.zolexx.rawi.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.ui.Cover
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.Message
import io.github.zolexx.rawi.ui.Screen
import io.github.zolexx.rawi.ui.ScrollBox
import io.github.zolexx.rawi.ui.checkForNewChapters
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** New chapters the library checks found, by day, newest first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatesScreen() {
    val nav = LocalNav.current
    val context = LocalContext.current
    Rawi.library.state.collectAsState().value
    Rawi.library.showHidden.collectAsState().value
    Rawi.settings.adultSources.state.collectAsState().value
    val updates = Rawi.library.updates.filterNot { Rawi.library.isHidden(it.manga) }
    var clearing by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Updates") },
                actions = {
                    IconButton({
                        checkForNewChapters(context)
                        Toast.makeText(context, "Checking your library for new chapters…", Toast.LENGTH_SHORT).show()
                    }) { Icon(Icons.Default.Refresh, "Check for new chapters") }
                    if (updates.isNotEmpty()) IconButton({ clearing = true }) { Icon(Icons.Default.Delete, "Clear this list") }
                },
            )
        },
    ) { padding ->
        if (updates.isEmpty()) {
            Message(
                "No new chapters yet",
                "Rawi checks the series in your library for new chapters every few hours. New ones show here. Tap refresh to check now.",
                Modifier.fillMaxSize().padding(padding),
            )
            return@Scaffold
        }
        val list = rememberLazyListState()
        ScrollBox(list) {
            LazyColumn(state = list, contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 16.dp)) {
                updates.groupBy { dayLabel(it.at) }.forEach { (day, items) ->
                    item(key = "day-$day") {
                        Text(
                            day,
                            Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    items(items, key = { it.key }) { update ->
                        val read = update.chapterUrl in Rawi.library.readChapters(update.manga)
                        ListItem(
                            headlineContent = { Text(update.manga.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                Text(
                                    update.chapterName,
                                    color = if (read) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingContent = {
                                Cover(
                                    update.manga.thumbnailUrl,
                                    Rawi.extensions.source(update.manga.sourceId),
                                    Modifier.width(44.dp).height(64.dp).clip(RoundedCornerShape(6.dp)),
                                )
                            },
                            trailingContent = {
                                if (!read) Text("New", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            },
                            modifier = Modifier.clickable { nav.push(Screen.Manga(update.manga)) },
                        )
                    }
                }
            }
        }
    }
    if (clearing) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            title = { Text("Clear updates?") },
            text = { Text("This empties the list. Your library and reading progress stay as they are.") },
            confirmButton = {
                TextButton({
                    Rawi.library.clearUpdates()
                    clearing = false
                }) { Text("Clear") }
            },
            dismissButton = { TextButton({ clearing = false }) { Text("Cancel") } },
        )
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("d MMM yyyy")

private fun dayLabel(at: Long): String {
    val day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(dayFormat)
    }
}
