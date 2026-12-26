package io.github.zolexx.rawi.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import io.github.zolexx.rawi.Rawi
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.heightIn
import io.github.zolexx.rawi.translate.SeriesMemory
import io.github.zolexx.rawi.translate.TranslateIcon
import java.io.File
import io.github.zolexx.rawi.data.DownloadInfo
import io.github.zolexx.rawi.data.DownloadProgress
import io.github.zolexx.rawi.data.DownloadTask
import io.github.zolexx.rawi.data.MangaRef
import io.github.zolexx.rawi.ui.DownloadDoneIcon
import io.github.zolexx.rawi.ui.DownloadIcon
import io.github.zolexx.rawi.ui.Cover
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.SyncIcon
import io.github.zolexx.rawi.ui.Message
import io.github.zolexx.rawi.ui.Screen
import io.github.zolexx.rawi.ui.rememberScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import io.github.zolexx.rawi.ui.ScrollBox
import androidx.compose.foundation.lazy.rememberLazyListState
import io.github.zolexx.rawi.ui.SideRow

private fun SManga.isUrlSet() = runCatching { url }.getOrNull()?.isNotEmpty() == true

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MangaScreen(ref: MangaRef, resume: Boolean = false) {
    val nav = LocalNav.current
    val source = Rawi.extensions.source(ref.sourceId)
    if (source == null) {
        Message(ref.title, "Install this series' source extension to open it.", action = "Back" to { nav.pop() })
        return
    }
    Rawi.library.state.collectAsState().value
    var manga by rememberScreen("manga") { mutableStateOf<SManga?>(null) }
    var chapters by rememberScreen("chapters") { mutableStateOf<List<SChapter>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by rememberScreen("attempt") { mutableIntStateOf(0) }
    // Coming back from the reader keeps the loaded chapters instead of fetching again.
    var loaded by rememberScreen("loaded") { mutableIntStateOf(-1) }
    var expanded by remember { mutableStateOf(false) }
    var offlineNote by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(attempt) {
        if (loaded == attempt) return@LaunchedEffect
        error = null
        try {
            withContext(Dispatchers.IO) {
                val update = source.getMangaUpdate(ref.toSManga(), emptyList(), fetchDetails = true, fetchChapters = true)
                // The source may leave the URL out of the details it returns.
                manga = update.manga().also { if (!it.isUrlSet()) it.url = ref.url }
                chapters = update.chapters()
            }
            loaded = attempt
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val message = e.message ?: e.javaClass.simpleName
            // Without the site, downloaded chapters can still be read.
            val offline = Rawi.downloads.savedChapters(ref)
            if (chapters == null && offline.isNotEmpty()) {
                chapters = offline
                offlineNote = "Couldn't reach the site ($message). Showing downloaded chapters."
            } else {
                error = message
            }
        }
    }

    val details = manga
    val current = ref.copy(
        title = details?.title?.takeIf { it.isNotBlank() } ?: ref.title,
        thumbnailUrl = details?.thumbnail_url ?: ref.thumbnailUrl,
    )
    val saved = Rawi.library.isSaved(ref)
    val progress = Rawi.library.progress(ref)
    val read = Rawi.library.readChapters(ref)
    var chapterMenu by remember { mutableStateOf<Int?>(null) }
    var pickingLists by remember { mutableStateOf(false) }
    var twins by remember { mutableStateOf<List<MangaRef>>(emptyList()) }
    var downloadMenu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    val oldestFirst by Rawi.settings.chapterOldestFirst.state.collectAsState()
    val unreadOnly by Rawi.settings.chapterUnreadOnly.state.collectAsState()
    var tracking by remember { mutableStateOf(false) }
    var editingNames by remember { mutableStateOf(false) }
    val downloaded by Rawi.downloads.done.collectAsState()
    val queue by Rawi.downloads.queue.collectAsState()
    val downloading by Rawi.downloads.progress.collectAsState()
    val queueKeys = queue.map { it.key }.toSet()
    val savedHere = downloaded.keys.count { it.startsWith(ref.key + "|") }
    val queuedHere = queue.filter { it.manga.key == ref.key }

    LaunchedEffect(chapters, saved) {
        val list = chapters ?: return@LaunchedEffect
        if (saved) withContext(Dispatchers.IO) { Rawi.library.setChapters(ref, list.map { it.url }) }
    }

    fun open(index: Int, page: Int = 0) {
        val list = chapters ?: return
        nav.push(Screen.Reader(current, list, index, page))
    }

    // From "Continue reading": straight into the reader, once; coming back shows this page.
    var resumePending by rememberScreen("resume") { mutableStateOf(resume) }
    LaunchedEffect(chapters) {
        val list = chapters ?: return@LaunchedEffect
        if (!resumePending) return@LaunchedEffect
        resumePending = false
        val p = progress ?: return@LaunchedEffect
        list.indexOfFirst { it.url == p.chapterUrl }.takeIf { it >= 0 }?.let { open(it, p.page) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(current.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton({ nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    chapters?.takeIf { it.isNotEmpty() }?.let { list ->
                        Box {
                            IconButton({ downloadMenu = true }) { Icon(DownloadIcon, "Download") }
                            DropdownMenu(downloadMenu, { downloadMenu = false }) {
                                val unread = list.filter { it.url !in read }
                                @Composable fun item(label: String, action: () -> Unit) = DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        action()
                                        downloadMenu = false
                                    },
                                )
                                // Chapters are listed newest first, so the next unread ones are at the end.
                                if (unread.isNotEmpty()) item("Download next 5 unread") { Rawi.downloads.enqueue(current, unread.takeLast(5)) }
                                if (unread.isNotEmpty()) item("Download all unread (${unread.size})") { Rawi.downloads.enqueue(current, unread) }
                                item("Download all chapters (${list.size})") { Rawi.downloads.enqueue(current, list) }
                                if (queuedHere.isNotEmpty()) item("Cancel downloads (${queuedHere.size})") { queuedHere.forEach(Rawi.downloads::cancel) }
                                if (savedHere > 0) item("Delete downloads ($savedHere)") { list.forEach { Rawi.downloads.delete(ref, it.url) } }
                                val original = list.filter { downloaded["${ref.key}|${it.url}"]?.let { d -> d.translatedTo == null } == true }
                                if (original.isNotEmpty()) item("Translate saved chapters (${original.size})") { Rawi.downloads.translateSaved(current, original) }
                                val translateDownloads by Rawi.settings.translateDownloads.state.collectAsState()
                                DropdownMenuItem(
                                    text = { Text("Save downloads translated") },
                                    trailingIcon = { Checkbox(translateDownloads, null) },
                                    onClick = { Rawi.settings.translateDownloads.set(!translateDownloads) },
                                )
                            }
                        }
                    }
                    IconButton({ tracking = true }) { Icon(SyncIcon, "Tracking") }
                    (source as? HttpSource)?.let { http ->
                        TextButton({ nav.push(Screen.Web(runCatching { http.getMangaUrl(current.toSManga()) }.getOrDefault(http.baseUrl))) }) {
                            Text("WebView")
                        }
                    }
                },
            )
        },
    ) { padding ->
        val mangaList = rememberLazyListState()
        ScrollBox(mangaList) {
            LazyColumn(state = mangaList, contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 24.dp)) {
                item {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Cover(current.thumbnailUrl, source, Modifier.width(110.dp).height(165.dp).clip(RoundedCornerShape(12.dp)))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(current.title, style = MaterialTheme.typography.titleLarge)
                            details?.author?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                            Text(
                                source.name + (details?.let { " · " + statusText(it.status) } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                item {
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({
                            // The same series already saved, maybe from another source: ask first.
                            val similar = if (saved) emptyList() else Rawi.library.similar(current)
                            if (similar.isNotEmpty()) {
                                twins = similar
                            } else {
                                Rawi.library.toggle(current)
                                // Adding asks which lists it goes in, as long as there are lists.
                                if (!saved && Rawi.library.lists.isNotEmpty()) pickingLists = true
                            }
                        }) {
                            Icon(if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (saved) "In library" else "Add to library")
                        }
                        if (saved) {
                            FilledTonalIconButton({ pickingLists = true }) { Icon(Icons.AutoMirrored.Filled.List, "Lists") }
                        }
                        val list = chapters
                        if (!list.isNullOrEmpty()) {
                            val resumeIndex = progress?.let { p -> list.indexOfFirst { it.url == p.chapterUrl } }?.takeIf { it >= 0 }
                            Button({ if (resumeIndex != null) open(resumeIndex, progress.page) else open(list.lastIndex) }) {
                                Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (resumeIndex != null) "Resume" else "Start reading")
                            }
                        }
                    }
                }
                downloading?.takeIf { it.task.manga.key == ref.key }?.let { p ->
                    item {
                        Card(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(
                                    "Downloading ${p.task.chapterName}" + if (queuedHere.size > 1) " · ${queuedHere.size - 1} more after it" else "",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(p.text, style = MaterialTheme.typography.bodySmall)
                                LinearProgressIndicator(
                                    progress = { p.fraction },
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                )
                            }
                        }
                    }
                }
                offlineNote?.let { note ->
                    item { Text(note, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error) }
                }
                details?.description?.takeIf { it.isNotBlank() }?.let { description ->
                    item {
                        Text(
                            description,
                            Modifier.padding(16.dp).clickable { expanded = !expanded },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = if (expanded) Int.MAX_VALUE else 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                item {
                    AssistChip(
                        { editingNames = true },
                        label = { Text("Names & terms") },
                        leadingIcon = { Icon(TranslateIcon, null, Modifier.size(18.dp)) },
                        modifier = Modifier.padding(start = 16.dp),
                    )
                }
                details?.genre?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)?.takeIf { it.isNotEmpty() }?.let { genres ->
                    item {
                        SideRow(contentPadding = PaddingValues(horizontal = 16.dp), spacing = 6.dp) {
                            items(genres) { AssistChip({}, label = { Text(it) }) }
                        }
                    }
                }
                val list = chapters
                when {
                    error != null -> item {
                        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Couldn't load: $error")
                            TextButton({ attempt++ }) { Text("Retry") }
                        }
                    }
                    list == null -> item {
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                        }
                    }
                    else -> {
                        // The source's index stays with each chapter: opening and "this and older" go by it.
                        val shown = list.withIndex().toList()
                            .let { if (oldestFirst) it.asReversed() else it }
                            .filter { !unreadOnly || it.value.url !in read }
                        item {
                            val unread = list.count { it.url !in read }
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${list.size} chapters" + if (unread in 1 until list.size) " · $unread unread" else "",
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Box {
                                    TextButton({ sortMenu = true }) {
                                        Text((if (oldestFirst) "Oldest first" else "Newest first") + if (unreadOnly) " · Unread" else "")
                                        Icon(Icons.Default.ArrowDropDown, null)
                                    }
                                    DropdownMenu(sortMenu, { sortMenu = false }) {
                                        listOf("Newest first" to false, "Oldest first" to true).forEach { (label, oldest) ->
                                            DropdownMenuItem(
                                                text = { Text(label) },
                                                trailingIcon = { if (oldestFirst == oldest) Icon(Icons.Default.Check, null) },
                                                onClick = {
                                                    Rawi.settings.chapterOldestFirst.set(oldest)
                                                    sortMenu = false
                                                },
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Unread only") },
                                            trailingIcon = { Checkbox(unreadOnly, null) },
                                            onClick = {
                                                Rawi.settings.chapterUnreadOnly.set(!unreadOnly)
                                                sortMenu = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        if (shown.isEmpty()) item {
                            Text("No unread chapters.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(shown, key = { it.value.url + it.index }) { (i, chapter) ->
                            val isRead = chapter.url in read
                            Box {
                                ListItem(
                                    headlineContent = { Text(chapter.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = {
                                        val parts = listOfNotNull(
                                            if (isRead) "Read" else null,
                                            chapter.date_upload.takeIf { it > 0 }?.let { DateFormat.getDateInstance().format(Date(it)) },
                                            chapter.scanlator?.takeIf { it.isNotBlank() },
                                            downloaded["${ref.key}|${chapter.url}"]?.let { if (it.translatedTo != null) "Saved translated" else "Saved" },
                                            if (progress?.chapterUrl == chapter.url && !isRead) "Page ${progress.page + 1}" else null,
                                        )
                                        if (parts.isNotEmpty()) Text(parts.joinToString(" · "), maxLines = 1)
                                    },
                                    trailingContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (isRead) Icon(Icons.Default.CheckCircle, "Read", tint = MaterialTheme.colorScheme.primary)
                                            DownloadButton(current, chapter, downloaded, queueKeys, downloading)
                                        }
                                    },
                                    modifier = Modifier
                                        .alpha(if (isRead) 0.55f else 1f)
                                        .combinedClickable(onLongClick = { chapterMenu = i }) { open(i) },
                                )
                                DropdownMenu(chapterMenu == i, { chapterMenu = null }) {
                                    DropdownMenuItem(
                                        text = { Text(if (isRead) "Mark as unread" else "Mark as read") },
                                        onClick = {
                                            Rawi.library.markRead(ref, listOf(chapter.url), !isRead)
                                            chapterMenu = null
                                        },
                                    )
                                    // Sources list chapters newest first, so older ones come after this one.
                                    DropdownMenuItem(
                                        text = { Text("Mark this and older as read") },
                                        onClick = {
                                            Rawi.library.markRead(ref, list.drop(i).map { it.url }, true)
                                            chapterMenu = null
                                        },
                                    )
                                    if (downloaded["${ref.key}|${chapter.url}"]?.translatedTo == null && "${ref.key}|${chapter.url}" in downloaded) {
                                        DropdownMenuItem(
                                            text = { Text("Translate saved chapter") },
                                            onClick = {
                                                Rawi.downloads.translateSaved(current, listOf(chapter))
                                                chapterMenu = null
                                            },
                                        )
                                    }
                                    if ("${ref.key}|${chapter.url}" in downloaded) {
                                        DropdownMenuItem(
                                            text = { Text("Delete download") },
                                            onClick = {
                                                Rawi.downloads.delete(ref, chapter.url)
                                                chapterMenu = null
                                            },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Mark this and newer as unread") },
                                        onClick = {
                                            Rawi.library.markRead(ref, list.take(i + 1).map { it.url }, false)
                                            chapterMenu = null
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (pickingLists) ListPickerDialog(current) { pickingLists = false }
    if (twins.isNotEmpty()) {
        AlreadySavedDialog(
            current, twins,
            onAdd = {
                Rawi.library.toggle(current)
                twins = emptyList()
                if (Rawi.library.lists.isNotEmpty()) pickingLists = true
            },
            onReplace = {
                // The new one takes the old one's lists.
                val lists = twins.flatMap { Rawi.library.listsOf(it) }.toSet()
                twins.forEach { Rawi.library.toggle(it) }
                Rawi.library.toggle(current)
                if (lists.isNotEmpty()) Rawi.library.setLists(current, lists)
                twins = emptyList()
            },
            onDismiss = { twins = emptyList() },
        )
    }
    if (tracking) TrackingDialog(current, chapters.orEmpty()) { tracking = false }
    if (editingNames) NamesDialog(ref.seriesId) { editingNames = false }
}

/**
 * The series' names and terms, kept the same in every translation: Google gets them as fixed words
 * and the AI as its glossary. The AI adds the ones it meets; the user can add, fix or remove them.
 */
@Composable
private fun NamesDialog(seriesId: Long, onDismiss: () -> Unit) {
    val memory = remember { SeriesMemory.forSeries(File(Rawi.app.filesDir, "translate_memory"), seriesId) }
    var terms by remember { mutableStateOf(memory.glossary) }
    // The term being edited; "" adds a new one.
    var editing by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Names & terms") },
        text = {
            Column {
                Text(
                    "Every translation of this series uses these. AI translation adds the names it meets; add or fix any here.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (terms.isEmpty()) Text("None yet.", Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                val list = rememberLazyListState()
                ScrollBox(list, Modifier.heightIn(max = 360.dp).padding(top = 8.dp)) {
                    LazyColumn(state = list) {
                        items(terms.entries.toList(), key = { it.key }) { (term, translation) ->
                            ListItem(
                                headlineContent = { Text(translation) },
                                supportingContent = { Text(term) },
                                trailingContent = {
                                    IconButton({
                                        memory.setTerm(term, null)
                                        terms = memory.glossary
                                    }) { Icon(Icons.Default.Delete, "Remove $term") }
                                },
                                modifier = Modifier.clickable { editing = term },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Done") } },
        dismissButton = { TextButton({ editing = "" }) { Text("Add") } },
    )
    editing?.let { old ->
        var term by remember(old) { mutableStateOf(old) }
        var translation by remember(old) { mutableStateOf(terms[old].orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (old.isEmpty()) "Add a name or term" else "Edit") },
            text = {
                Column {
                    OutlinedTextField(term, { term = it }, Modifier.fillMaxWidth(), label = { Text("As written in the original") }, singleLine = true)
                    OutlinedTextField(
                        translation, { translation = it }, Modifier.fillMaxWidth().padding(top = 8.dp),
                        label = { Text("Translation") }, singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton({
                    if (old.isNotEmpty() && old != term.trim()) memory.setTerm(old, null)
                    memory.setTerm(term.trim(), translation)
                    terms = memory.glossary
                    editing = null
                }, enabled = term.isNotBlank() && translation.isNotBlank()) { Text("Save") }
            },
            dismissButton = { TextButton({ editing = null }) { Text("Cancel") } },
        )
    }
}

/** A chapter's download state: tap to download, tap a waiting one to cancel. */
@Composable
private fun DownloadButton(
    manga: MangaRef,
    chapter: SChapter,
    downloaded: Map<String, DownloadInfo>,
    queued: Set<String>,
    downloading: DownloadProgress?,
) {
    val key = "${manga.key}|${chapter.url}"
    val info = downloaded[key]
    // A saved chapter can be in the queue too, while it is being translated.
    when {
        downloading?.task?.key == key -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(progress = { downloading.fraction }, modifier = Modifier.size(24.dp))
        }
        key in queued -> IconButton({ Rawi.downloads.cancel(DownloadTask(manga, chapter.url, chapter.name)) }) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        info != null -> Icon(
            DownloadDoneIcon,
            if (info.translatedTo != null) "Downloaded, translated" else "Downloaded",
            Modifier.padding(12.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        else -> IconButton({ Rawi.downloads.enqueue(manga, listOf(chapter)) }) {
            Icon(DownloadIcon, "Download ${chapter.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun statusText(status: Int) = when (status) {
    SManga.ONGOING -> "Ongoing"
    SManga.COMPLETED -> "Completed"
    SManga.ON_HIATUS -> "On hiatus"
    SManga.CANCELLED -> "Cancelled"
    SManga.PUBLISHING_FINISHED -> "Publishing finished"
    else -> "Unknown status"
}
