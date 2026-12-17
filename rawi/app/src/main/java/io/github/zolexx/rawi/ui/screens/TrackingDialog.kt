package io.github.zolexx.rawi.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.source.model.SChapter
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.MangaRef
import io.github.zolexx.rawi.data.TrackLink
import io.github.zolexx.rawi.data.TrackService
import io.github.zolexx.rawi.data.Tracking
import io.github.zolexx.rawi.ui.Cover
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Which AniList / MyAnimeList entry a series is linked to, and how far Rawi has marked it. */
@Composable
fun TrackingDialog(manga: MangaRef, chapters: List<SChapter>, onDismiss: () -> Unit) {
    Rawi.library.state.collectAsState().value
    val tracks = Rawi.library.tracks(manga)
    val services = TrackService.entries.filter(Tracking::connected)
    var searching by remember { mutableStateOf<TrackService?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tracking") },
        text = {
            if (services.isEmpty()) {
                Text("Connect AniList or MyAnimeList in Settings > Tracking first.")
            } else {
                Column {
                    services.forEach { service ->
                        val link = tracks[service.name]
                        ListItem(
                            headlineContent = { Text(service.label) },
                            supportingContent = {
                                Text(
                                    link?.let { "${it.title}\nChapter ${it.progress}" + (it.total?.let { t -> " of $t" } ?: "") }
                                        ?: "Not linked. Tap to find this series.",
                                )
                            },
                            trailingContent = {
                                if (link != null) TextButton({ Rawi.library.setTrack(manga, service, null) }) { Text("Unlink") }
                            },
                            modifier = Modifier.clickable { searching = service },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Close") } },
    )
    searching?.let { service ->
        val read = Rawi.library.readChapters(manga)
        val chaptersRead = chapters.filter { it.url in read }.mapNotNull(Tracking::chapterNumber).maxOrNull() ?: 0
        TrackSearchDialog(manga, service, chaptersRead) { searching = null }
    }
}

@Composable
private fun TrackSearchDialog(manga: MangaRef, service: TrackService, chaptersRead: Int, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf(manga.title) }
    var search by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf<List<TrackLink>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var linking by remember { mutableStateOf(false) }
    LaunchedEffect(search) {
        results = null
        error = null
        try {
            results = withContext(Dispatchers.IO) { Tracking.search(service, query) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "Search failed: ${e.message}"
        }
    }
    fun link(result: TrackLink) {
        linking = true
        Rawi.scope.launch(Dispatchers.Main) {
            val outcome = runCatching { withContext(Dispatchers.IO) { Tracking.link(manga, service, result, chaptersRead) } }
            Toast.makeText(
                context,
                outcome.fold({ "Linked to ${result.title}" }, { "Linked, but couldn't update ${service.label}: ${it.message}" }),
                Toast.LENGTH_LONG,
            ).show()
            onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Find on ${service.label}") },
        text = {
            Column {
                OutlinedTextField(
                    query, { query = it },
                    Modifier.fillMaxWidth(),
                    label = { Text("Title") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search++ }),
                )
                val found = results
                when {
                    error != null -> Text(error.orEmpty(), Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error)
                    found == null || linking ->
                        CircularProgressIndicator(Modifier.padding(16.dp).align(Alignment.CenterHorizontally))
                    found.isEmpty() -> Text("Nothing found. Try another title.", Modifier.padding(top = 12.dp))
                    else -> LazyColumn(Modifier.heightIn(max = 400.dp).padding(top = 8.dp)) {
                        items(found) { result ->
                            ListItem(
                                leadingContent = { Cover(result.cover, null, Modifier.size(40.dp, 60.dp).clip(RoundedCornerShape(4.dp))) },
                                headlineContent = { Text(result.title) },
                                supportingContent = result.total?.let { { Text("$it chapters") } },
                                modifier = Modifier.clickable { link(result) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({ search++ }, enabled = !linking) { Text("Search") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
