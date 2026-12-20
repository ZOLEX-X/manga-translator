package io.github.zolexx.rawi.ui.screens

import androidx.compose.foundation.clickable
import java.util.Locale
import java.time.format.TextStyle
import io.github.zolexx.rawi.data.Stats
import androidx.compose.ui.Alignment
import androidx.compose.material3.Card
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.ui.Cover
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.Message
import io.github.zolexx.rawi.ui.Screen
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import io.github.zolexx.rawi.ui.ScrollBox
import androidx.compose.foundation.lazy.rememberLazyListState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen() {
    val nav = LocalNav.current
    Rawi.library.state.collectAsState().value
    val installed by Rawi.extensions.installed.collectAsState()
    Rawi.library.showHidden.collectAsState().value
    val entries = Rawi.library.history().filterNot { Rawi.library.isHidden(it.manga) }
    var confirmClear by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("History") },
                actions = { if (entries.isNotEmpty()) TextButton({ confirmClear = true }) { Text("Clear all") } },
            )
        },
    ) { padding ->
        if (entries.isEmpty() && Rawi.library.stats.isEmpty()) {
            Message(
                "Nothing read yet",
                "Series you read show up here, newest first, with the chapter and page you stopped at.",
                Modifier.fillMaxSize().padding(padding),
            )
            return@Scaffold
        }
        val zone = ZoneId.systemDefault()
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        val historyList = rememberLazyListState()
        ScrollBox(historyList) {
            LazyColumn(state = historyList, contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 16.dp)) {
                item { StatsCard() }
                entries.groupBy { Instant.ofEpochMilli(it.progress.at).atZone(zone).toLocalDate() }.forEach { (day, list) ->
                    item(key = "day $day") {
                        Text(
                            dayLabel(day),
                            Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    items(list, key = { it.manga.key }) { entry ->
                        val source = installed.let { Rawi.extensions.source(entry.manga.sourceId) }
                        val at = Instant.ofEpochMilli(entry.progress.at).atZone(zone)
                        ListItem(
                            leadingContent = {
                                Cover(entry.manga.thumbnailUrl, source, Modifier.width(52.dp).height(74.dp).clip(RoundedCornerShape(8.dp)))
                            },
                            headlineContent = { Text(entry.manga.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                Text(
                                    "${entry.progress.chapterName} · page ${entry.progress.page + 1} · ${time.format(at)}",
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingContent = {
                                IconButton({ Rawi.library.removeHistory(entry.manga) }) { Icon(Icons.Default.Close, "Remove from history") }
                            },
                            modifier = Modifier.clickable { nav.push(Screen.Manga(entry.manga)) },
                        )
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear history?") },
            text = { Text("Your place in each series and your read chapters are kept.") },
            confirmButton = {
                TextButton({
                    Rawi.library.clearHistory()
                    confirmClear = false
                }) { Text("Clear") }
            },
            dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } },
        )
    }
}

/** Streak, today, this week and all time, with a bar for each of the last 7 days. */
@Composable
private fun StatsCard() {
    val days = Rawi.library.stats
    val today = LocalDate.now()
    val week = Stats.lastDays(days, today, 7)
    val todayStats = week.last().second
    val streak = Stats.streak(days, today)
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                StatTile("Streak", if (streak == 1) "1 day" else "$streak days")
                StatTile("Today", minutes(todayStats.readMs))
                StatTile("This week", "${week.sumOf { it.second.chapters }} ch.")
                StatTile("All time", "${days.values.sumOf { it.chapters }} ch.")
            }
            val max = week.maxOf { it.second.readMs }.coerceAtLeast(1)
            Row(
                Modifier.fillMaxWidth().height(72.dp).padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                week.forEach { (day, stats) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height((40 * stats.readMs / max).toInt().coerceAtLeast(2).dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (day == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        )
                        Text(
                            day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Text(
                "Reading time this week: ${minutes(week.sumOf { it.second.readMs })} · all time: ${minutes(days.values.sumOf { it.readMs })}",
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatTile(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun minutes(ms: Long): String {
    val m = ms / 60_000
    return if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"
}

private fun dayLabel(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
}
