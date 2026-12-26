package io.github.zolexx.rawi.ui.screens

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.ext.InstalledExtension
import io.github.zolexx.rawi.ext.RepoExtension
import io.github.zolexx.rawi.ext.SourceKind
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.Message
import io.github.zolexx.rawi.ui.PinIcon
import io.github.zolexx.rawi.ui.PinOutlineIcon
import io.github.zolexx.rawi.ui.Screen
import io.github.zolexx.rawi.ui.ScrollBox
import io.github.zolexx.rawi.ui.SideRow
import io.github.zolexx.rawi.ui.languageName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private var lastBrowseTab = 0

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen() {
    val nav = LocalNav.current
    var tab by rememberSaveable { mutableIntStateOf(lastBrowseTab) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Browse") },
                actions = {
                    IconButton({ nav.push(Screen.GlobalSearch()) }) { Icon(Icons.Default.Search, "Search all sources") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(top = padding.calculateTopPadding())) {
            PrimaryTabRow(selectedTabIndex = tab) {
                listOf("Sources", "Extensions").forEachIndexed { i, label ->
                    Tab(tab == i, onClick = { tab = i; lastBrowseTab = i }, text = { Text(label) })
                }
            }
            if (tab == 0) SourcesTab { tab = 1; lastBrowseTab = 1 } else ExtensionsTab()
        }
    }
}

/** Languages every reader sees: sources that cover many languages at once. */
private val MULTI = setOf("all", "mul", "", "other", "und")

fun pinnedSourceIds(pref: String): Set<Long> = pref.split(',').mapNotNull { it.trim().toLongOrNull() }.toSet()

private fun togglePin(id: Long, pinned: Set<Long>) =
    Rawi.settings.pinnedSources.set((if (id in pinned) pinned - id else pinned + id).joinToString(","))

fun chosenLanguages(pref: String): Set<String> = pref.split(',').map(String::trim).filter(String::isNotEmpty).toSet()

/** A source or extension language passes when it is picked, or its base language is ("es-419" for "es"). */
fun languageShown(lang: String, chosen: Set<String>): Boolean =
    chosen.isEmpty() || lang in MULTI || lang in chosen || lang.substringBefore('-') in chosen

/** The chip that opens [LanguageRowDialog]. */
private fun androidx.compose.foundation.lazy.LazyListScope.editLanguagesChip(onClick: () -> Unit) = item {
    AssistChip(onClick, label = { Text("Edit") }, leadingIcon = { Icon(Icons.Default.Edit, "Edit languages") })
}

/** Picks the languages the language rows offer (Settings.barLangs). None picked offers them all. */
@Composable
private fun LanguageRowDialog(onDismiss: () -> Unit) {
    val installed = visibleExtensions()
    val repos by Rawi.extensions.repos.collectAsState()
    val languages = (installed.flatMap { ext -> ext.sources.map { it.lang } } + repos.flatMap { it.extensions }.map { it.lang })
        .filter { it !in MULTI }.distinct().sortedBy { languageName(it).lowercase() }
    var picked by remember { mutableStateOf(chosenLanguages(Rawi.settings.barLangs.get())) }
    fun save(langs: Set<String>) {
        Rawi.settings.barLangs.set(langs.joinToString(","))
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Languages to show") },
        text = {
            Column {
                Text(
                    "Only these languages appear in the language rows. Pick none to show every language.",
                    style = MaterialTheme.typography.bodySmall,
                )
                val state = rememberLazyListState()
                ScrollBox(state, Modifier.heightIn(max = 360.dp).padding(top = 8.dp)) {
                    LazyColumn(state = state) {
                        items(languages, key = { it }) { code ->
                            Row(
                                Modifier.fillMaxWidth().clickable { picked = if (code in picked) picked - code else picked + code },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(code in picked, null)
                                Text(languageName(code))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({ save(picked) }) { Text("Save") } },
        dismissButton = {
            Row {
                TextButton({ save(emptySet()) }) { Text("Show all") }
                TextButton(onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun LanguageChips(languages: List<String>, chosen: Set<String>) {
    val barPref by Rawi.settings.barLangs.state.collectAsState()
    val bar = chosenLanguages(barPref)
    var editing by remember { mutableStateOf(false) }
    SideRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        spacing = 8.dp,
    ) {
        editLanguagesChip { editing = true }
        item {
            FilterChip(chosen.isEmpty(), { Rawi.settings.sourceLangs.set("") }, label = { Text("All languages") })
        }
        // A picked language stays so it can be turned off.
        items(languages.filter { it in chosen || languageShown(it, bar) }, key = { it }) { code ->
            val on = code in chosen
            FilterChip(
                on,
                {
                    val next = if (on) chosen - code else chosen + code
                    Rawi.settings.sourceLangs.set(next.joinToString(","))
                },
                label = { Text(languageName(code)) },
            )
        }
    }
    if (editing) LanguageRowDialog { editing = false }
}

@Composable
private fun SourcesTab(openExtensions: () -> Unit) {
    val nav = LocalNav.current
    val installed = visibleExtensions()
    val updates = pendingUpdates(installed)
    val loading by Rawi.extensions.loading.collectAsState()
    val langPref by Rawi.settings.sourceLangs.state.collectAsState()
    val chosen = chosenLanguages(langPref)
    val pinPref by Rawi.settings.pinnedSources.state.collectAsState()
    val pinned = pinnedSourceIds(pinPref)
    var query by rememberSaveable { mutableStateOf("") }
    var removing by remember { mutableStateOf<InstalledExtension?>(null) }
    val all = installed.filter { it.error == null }.flatMap { ext -> ext.sources.map { ext to it } }
    // Picked languages first, so turning one off is easy.
    val languages = all.map { it.second.lang }.filter { it !in MULTI }.distinct()
        .sortedWith(compareBy({ it !in chosen }, { languageName(it) }))
    val matches = all.filter { query.isBlank() || it.second.name.contains(query, ignoreCase = true) }
    val pinnedSources = matches.filter { it.second.id in pinned }.sortedBy { it.second.name.lowercase() }
    val sources = all
        .filter { it.second.id !in pinned }
        .filter { languageShown(it.second.lang, chosen) }
        .filter { query.isBlank() || it.second.name.contains(query, ignoreCase = true) }
        .sortedWith(compareBy({ languageName(it.second.lang) }, { it.second.name.lowercase() }))
    if (installed.isEmpty() && !loading) {
        Message(
            "No sources yet",
            "Sources come from extensions. Add a repo and install one in the Extensions tab.",
            action = "Open Extensions" to openExtensions,
        )
        return
    }
    val sourcesList = rememberLazyListState()
    ScrollBox(sourcesList) {
        LazyColumn(state = sourcesList, contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                OutlinedTextField(
                    query, { query = it },
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp),
                    placeholder = { Text("Find a source") },
                    singleLine = true,
                )
            }
            item { LanguageChips(languages, chosen) }
            kindChips()
            updateAllBar(updates)
            if (pinnedSources.isNotEmpty()) {
                item(key = "h-pinned") { SectionTitle("Pinned") }
                pinnedSources.forEach { (ext, source) ->
                    item(key = "pin-${source.id}") {
                        ListItem(
                            headlineContent = { Text(source.name) },
                            supportingContent = { Text(listOfNotNull(languageName(source.lang), kindTag(ext.nsfw, ext.name)).joinToString(" · ")) },
                            leadingContent = { ExtensionIcon(ext.icon?.asImageBitmap(), null) },
                            trailingContent = {
                                IconButton({ togglePin(source.id, pinned) }) {
                                    Icon(PinIcon, "Unpin", tint = MaterialTheme.colorScheme.primary)
                                }
                            },
                            modifier = Modifier.combinedClickable(onLongClick = { removing = ext }) { nav.push(Screen.Source(source.id)) },
                        )
                    }
                }
            }
            var lastLang: String? = null
            sources.forEach { (ext, source) ->
                val lang = languageName(source.lang)
                if (lang != lastLang) {
                    lastLang = lang
                    item(key = "h-$lang") { SectionTitle(lang) }
                }
                item(key = source.id) {
                    val label = kindTag(ext.nsfw, ext.name)
                    ListItem(
                        headlineContent = { Text(source.name) },
                        supportingContent = label?.let { { Text(it) } },
                        leadingContent = { ExtensionIcon(ext.icon?.asImageBitmap(), null) },
                        trailingContent = {
                            IconButton({ togglePin(source.id, pinned) }) {
                                Icon(PinOutlineIcon, "Pin", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        modifier = Modifier.combinedClickable(onLongClick = { removing = ext }) { nav.push(Screen.Source(source.id)) },
                    )
                }
            }
            if (sources.isEmpty() && pinnedSources.isEmpty() && all.isNotEmpty()) {
                item {
                    Text(
                        "No sources in the picked languages. Tap a language above to show it.",
                        Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (all.isNotEmpty()) {
                item {
                    Text(
                        "Long-press a source to uninstall it.",
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    removing?.let { UninstallDialog(it) { removing = null } }
}

/** Asks before removing [ext]; one installed as its own app goes through Android's uninstall screen. */
@Composable
private fun UninstallDialog(ext: InstalledExtension, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Uninstall ${ext.name}?") },
        text = {
            Text(
                if (ext.isPrivate) {
                    "Its sources leave Browse. Series from it stay in your library and open again if you reinstall it."
                } else {
                    "It was installed as its own app, so Android will ask you to confirm."
                },
            )
        },
        confirmButton = {
            TextButton({
                onDismiss()
                Rawi.scope.launch(Dispatchers.Main) {
                    try {
                        Rawi.extensions.uninstall(ext)
                    } catch (e: Exception) {
                        Toast.makeText(context, e.message ?: "Couldn't uninstall", Toast.LENGTH_LONG).show()
                    }
                }
            }) { Text("Uninstall") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ExtensionIcon(bitmap: androidx.compose.ui.graphics.ImageBitmap?, url: String?) {
    val modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
    when {
        bitmap != null -> Image(bitmap, null, modifier)
        url != null -> AsyncImage(url, null, modifier)
        else -> Box(modifier)
    }
}

@Composable
private fun ExtensionsTab() {
    val scope = rememberCoroutineScope()
    val installed = visibleExtensions()
    val repos by Rawi.extensions.repos.collectAsState()
    val repoErrors by Rawi.extensions.repoErrors.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var lang by rememberSaveable { mutableStateOf<String?>(null) }
    val langPref by Rawi.settings.sourceLangs.state.collectAsState()
    val chosen = chosenLanguages(langPref)
    val barPref by Rawi.settings.barLangs.state.collectAsState()
    val bar = chosenLanguages(barPref)
    var editingLanguages by remember { mutableStateOf(false) }
    var addingRepo by remember { mutableStateOf(false) }
    val busy = remember { mutableStateMapOf<String, Boolean>() }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<InstalledExtension?>(null) }

    val adult by Rawi.settings.adultSources.state.collectAsState()
    val kind by Rawi.settings.sourceKind.state.collectAsState()
    val updates = pendingUpdates(installed)
    val updating by UpdateAll.running.collectAsState()
    val installedByPkg = installed.associateBy { it.pkg }
    val available = repos.flatMap { it.extensions }
        .filter { listed(it.nsfw, it.name, adult, kind) }
        .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
    val languages = available.map { it.lang }.distinct().sortedBy { if (it == "all") "" else it }
    // With no language chip tapped, the list shows the languages picked in the Sources tab.
    val shown = available.filter { if (lang == null) languageShown(it.lang, chosen) else it.lang == lang }
        .sortedBy { it.name.lowercase() }

    fun run(pkg: String, action: suspend () -> Unit) {
        busy[pkg] = true
        scope.launch {
            try {
                action()
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                busy.remove(pkg)
            }
        }
    }

    val extensionsList = rememberLazyListState()
    ScrollBox(extensionsList) {
        LazyColumn(state = extensionsList, contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Repos", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    IconButton(onClick = {
                        refreshing = true
                        scope.launch {
                            Rawi.extensions.refreshRepos()
                            Rawi.extensions.reload()
                            refreshing = false
                        }
                    }) {
                        if (refreshing) CircularProgressIndicator(Modifier.size(20.dp)) else Icon(Icons.Default.Refresh, "Refresh")
                    }
                    FilledTonalButton(onClick = { addingRepo = true }) {
                        Icon(Icons.Default.Add, null)
                        Text("Add repo")
                    }
                }
            }
            if (Rawi.extensions.repoUrls().isEmpty()) {
                item {
                    Text(
                        "No repo yet. Tap Add repo and paste the link of a Tachiyomi or Mihon extension repo " +
                            "(the link usually ends in index.min.json or index.pb).",
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(Rawi.extensions.repoUrls()) { url ->
                val repo = repos.firstOrNull { it.url == url }
                ListItem(
                    headlineContent = { Text(repo?.name ?: url, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text(
                            repoErrors[url]?.let { "Couldn't load: $it" }
                                ?: repo?.let { "${it.extensions.size} extensions" } ?: "Loading…",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingContent = {
                        IconButton(onClick = { Rawi.extensions.removeRepo(url) }) { Icon(Icons.Default.Delete, "Remove repo") }
                    },
                )
            }

            kindChips()
            if (installed.isNotEmpty()) {
                item { SectionTitle("Installed") }
                updateAllBar(updates)
                items(installed, key = { "i-" + it.pkg }) { ext ->
                    val update = repos.flatMap { it.extensions }.firstOrNull { it.pkg == ext.pkg && it.versionCode > ext.versionCode }
                    InstalledRow(ext, update, busy[ext.pkg] == true || ext.pkg in updating,
                        onUpdate = { update?.let { u -> run(ext.pkg) { Rawi.extensions.install(u) } } },
                        onUninstall = { removing = ext },
                        onTrust = { run(ext.pkg) { Rawi.extensions.trust(ext) } },
                    )
                }
            }

            if (repos.isNotEmpty()) {
                item { SectionTitle("Available") }
                item {
                    OutlinedTextField(
                        query, { query = it },
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        placeholder = { Text("Search extensions") },
                        singleLine = true,
                    )
                }
                item {
                    SideRow(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        spacing = 8.dp,
                    ) {
                        editLanguagesChip { editingLanguages = true }
                        item { FilterChip(lang == null, { lang = null }, label = { Text(if (chosen.isEmpty()) "All" else "My languages") }) }
                        items(languages.filter { it == lang || languageShown(it, bar) }) { code ->
                            FilterChip(lang == code, { lang = if (lang == code) null else code }, label = { Text(languageName(code)) })
                        }
                    }
                }
                items(shown.filter { it.pkg !in installedByPkg }, key = { "a-" + it.repoUrl + it.pkg }) { ext ->
                    AvailableRow(ext, busy[ext.pkg] == true) { run(ext.pkg) { Rawi.extensions.install(ext) } }
                }
            }
        }
    }

    if (addingRepo) AddRepoDialog(onDismiss = { addingRepo = false })
    if (editingLanguages) LanguageRowDialog { editingLanguages = false }
    removing?.let { UninstallDialog(it) { removing = null } }
    error?.let { msg ->
        AlertDialog(
            onDismissRequest = { error = null },
            confirmButton = { TextButton({ error = null }) { Text("OK") } },
            title = { Text("Something went wrong") },
            text = { Text(msg) },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun InstalledRow(
    ext: InstalledExtension,
    update: RepoExtension?,
    busy: Boolean,
    onUpdate: () -> Unit,
    onUninstall: () -> Unit,
    onTrust: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(ext.name) },
        supportingContent = {
            Text(
                listOfNotNull(
                    languageName(ext.lang),
                    "v${ext.versionName}",
                    kindTag(ext.nsfw, ext.name),
                    if (!ext.isPrivate) "installed as app" else null,
                    ext.error,
                ).joinToString(" · "),
                maxLines = 2,
                color = if (ext.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingContent = { ExtensionIcon(ext.icon?.asImageBitmap(), null) },
        trailingContent = {
            if (busy) {
                CircularProgressIndicator(Modifier.size(24.dp))
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!ext.trusted) TextButton(onTrust) { Text("Trust") } else if (update != null) TextButton(onUpdate) { Text("Update") }
                    IconButton(onUninstall) { Icon(Icons.Default.Delete, "Uninstall ${ext.name}") }
                }
            }
        },
    )
}

@Composable
private fun AvailableRow(ext: RepoExtension, busy: Boolean, onInstall: () -> Unit) {
    ListItem(
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ext.name)
            }
        },
        supportingContent = { Text(listOfNotNull(languageName(ext.lang), "v${ext.versionName}", kindTag(ext.nsfw, ext.name)).joinToString(" · ")) },
        leadingContent = { ExtensionIcon(null, ext.iconUrl) },
        trailingContent = {
            if (busy) CircularProgressIndicator(Modifier.size(24.dp)) else TextButton(onInstall) { Text("Install") }
        },
    )
}

@Composable
private fun AddRepoDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add extension repo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Paste the repo link. Rawi reads Tachiyomi and Mihon repos.")
                OutlinedTextField(url, { url = it }, Modifier.focusRequester(focus), placeholder = { Text("https://…/index.min.json") }, singleLine = true)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = url.isNotBlank() && !working,
                onClick = {
                    working = true
                    scope.launch {
                        try {
                            Rawi.extensions.addRepo(url)
                            Rawi.extensions.reload()
                            onDismiss()
                        } catch (e: Exception) {
                            error = "Couldn't read that repo: ${e.message}"
                        } finally {
                            working = false
                        }
                    }
                },
            ) { Text(if (working) "Adding…" else "Add") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

/** Installed extensions, leaving out 18+ and mixed ones unless those are turned on, then as the kind filter picks. */
@Composable
private fun visibleExtensions(): List<InstalledExtension> {
    val all by Rawi.extensions.installed.collectAsState()
    val adult by Rawi.settings.adultSources.state.collectAsState()
    val kind by Rawi.settings.sourceKind.state.collectAsState()
    return all.filter { listed(it.nsfw, it.name, adult, kind) }
}

private fun listed(nsfw: Boolean, name: String, adult: Boolean, kind: SourceKind) = if (adult) kind.shows(nsfw, name) else !nsfw

/** All, regular, mixed or 18+ sources; only while 18+ and mixed sources are on. */
private fun androidx.compose.foundation.lazy.LazyListScope.kindChips() = item {
    val adult by Rawi.settings.adultSources.state.collectAsState()
    val kind by Rawi.settings.sourceKind.state.collectAsState()
    if (!adult) return@item
    Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SourceKind.entries.forEach { k ->
            FilterChip(kind == k, { Rawi.settings.sourceKind.set(k) }, label = { Text(k.label) })
        }
    }
}

/** "Mixed" or "18+" for a source or extension of that kind, shown under its name. */
private fun kindTag(nsfw: Boolean, name: String): String? =
    SourceKind.contentKind(nsfw, name).takeIf { it != SourceKind.REGULAR }?.label

/** Installed extensions that their repo has a newer version of (trusted ones only), with that version. */
@Composable
private fun pendingUpdates(installed: List<InstalledExtension>): List<Pair<InstalledExtension, RepoExtension>> {
    val repos by Rawi.extensions.repos.collectAsState()
    val latest = repos.flatMap { it.extensions }
    return installed.filter { it.trusted }.mapNotNull { ext ->
        latest.filter { it.pkg == ext.pkg && it.versionCode > ext.versionCode }.maxByOrNull { it.versionCode }?.let { ext to it }
    }
}

/** Updates extensions one after another in the app's scope, so leaving Browse doesn't stop it. */
private object UpdateAll {
    val running = MutableStateFlow<Set<String>>(emptySet())
    val failed = MutableStateFlow<List<String>>(emptyList())

    fun start(list: List<Pair<InstalledExtension, RepoExtension>>) {
        if (running.value.isNotEmpty()) return
        running.value = list.map { it.first.pkg }.toSet()
        failed.value = emptyList()
        Rawi.scope.launch {
            for ((ext, update) in list) {
                runCatching { Rawi.extensions.install(update) }.onFailure { failed.value += ext.name }
                running.value -= ext.pkg
            }
        }
    }
}

/** "Updates for N sources" with one button for all of them, and progress while they update. */
private fun androidx.compose.foundation.lazy.LazyListScope.updateAllBar(updates: List<Pair<InstalledExtension, RepoExtension>>) = item {
    val running by UpdateAll.running.collectAsState()
    val failed by UpdateAll.failed.collectAsState()
    if (updates.isEmpty() && running.isEmpty() && failed.isEmpty()) return@item
    ListItem(
        headlineContent = {
            Text(
                when {
                    running.isNotEmpty() -> "Updating ${running.size} source${if (running.size == 1) "" else "s"}…"
                    updates.isNotEmpty() -> "Updates for ${updates.size} source${if (updates.size == 1) "" else "s"}"
                    else -> "Sources updated"
                },
            )
        },
        supportingContent = if (failed.isNotEmpty()) ({ Text("Couldn't update: ${failed.joinToString()}") }) else null,
        trailingContent = {
            when {
                running.isNotEmpty() -> CircularProgressIndicator(Modifier.size(20.dp))
                updates.isNotEmpty() -> FilledTonalButton({ UpdateAll.start(updates) }) { Text("Update all") }
            }
        },
    )
}
