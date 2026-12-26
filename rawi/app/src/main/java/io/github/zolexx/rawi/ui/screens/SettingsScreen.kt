package io.github.zolexx.rawi.ui.screens

import android.os.Build
import kotlinx.coroutines.launch
import io.github.zolexx.rawi.ui.Auth
import io.github.zolexx.rawi.data.LockAfter
import io.github.zolexx.rawi.data.Backup
import androidx.fragment.app.FragmentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.app.Activity
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.IconButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.zolexx.rawi.data.READ_ALOUD_SPEEDS
import io.github.zolexx.rawi.data.Sharpen
import io.github.zolexx.rawi.translate.TranslateIcon
import io.github.zolexx.rawi.ui.BookIcon
import io.github.zolexx.rawi.ui.DownloadIcon
import io.github.zolexx.rawi.ui.PaletteIcon
import io.github.zolexx.rawi.ui.SyncIcon
import io.github.zolexx.rawi.ui.VolumeIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.zolexx.rawi.BuildConfig
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.ANILIST_CLIENT_ID
import io.github.zolexx.rawi.data.MAL_CLIENT_ID
import io.github.zolexx.rawi.data.Pref
import io.github.zolexx.rawi.data.TrackService
import io.github.zolexx.rawi.data.Tracking
import io.github.zolexx.rawi.data.ReadingMode
import io.github.zolexx.rawi.data.TextSize
import io.github.zolexx.rawi.data.UpdateInterval
import io.github.zolexx.rawi.work.UpdateWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.zolexx.rawi.data.ThemeMode
import io.github.zolexx.rawi.translate.AiProvider
import io.github.zolexx.rawi.translate.BubbleFont
import io.github.zolexx.rawi.translate.TranslateEngine
import io.github.zolexx.rawi.translate.TranslateSource
import io.github.zolexx.rawi.translate.TranslateTarget
import io.github.zolexx.rawi.ui.theme.Palette
import io.github.zolexx.rawi.ui.theme.isDark
import io.github.zolexx.rawi.ui.theme.scheme

/** The pages of Settings, listed on its first page. */
private enum class Section(val title: String, val summary: String) {
    LOOK("Appearance", "Theme, colors, text size"),
    READER("Reader", "Reading mode, book page turns, sharpening, panel by panel, comparing, screen"),
    TRANSLATION("Translation", "Languages, translator, sound effects, AI"),
    READ_ALOUD("Read aloud", "Voice speed, going on to the next page"),
    DOWNLOADS("Downloads and updates", "Saved chapters, checks for new chapters"),
    SYNC("Sync and backup", "Phone and PC in step, backup files"),
    TRACKING("Tracking", "AniList and MyAnimeList"),
    PRIVACY("Privacy", "App lock, hidden lists"),
    ABOUT("About", "Version"),
    ;

    val icon: ImageVector
        get() = when (this) {
            LOOK -> PaletteIcon
            READER -> BookIcon
            TRANSLATION -> TranslateIcon
            READ_ALOUD -> VolumeIcon
            DOWNLOADS -> DownloadIcon
            SYNC -> SyncIcon
            TRACKING -> Icons.Default.CheckCircle
            PRIVACY -> Icons.Default.Lock
            ABOUT -> Icons.Default.Info
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    var section by rememberSaveable { mutableStateOf<Section?>(null) }
    BackHandler(enabled = section != null) { section = null }
    val open = section
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(open?.title ?: "Settings") },
                navigationIcon = {
                    if (open != null) IconButton({ section = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
            )
        },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 32.dp)) {
            when (open) {
                null -> items(Section.entries) { page ->
                    ListItem(
                        headlineContent = { Text(page.title) },
                        supportingContent = { Text(page.summary) },
                        leadingContent = { Icon(page.icon, null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable { section = page },
                    )
                }
                Section.LOOK -> lookRows()
                Section.READER -> readerRows()
                Section.TRANSLATION -> translationRows()
                Section.READ_ALOUD -> readAloudRows()
                Section.DOWNLOADS -> downloadRows()
                Section.SYNC -> {
                    item { Header("Sync") }
                    item {
                        var syncing by remember { mutableStateOf(false) }
                        ListItem(
                            headlineContent = { Text("Sync with another device") },
                            supportingContent = { Text("Library and reading progress the same on this phone and Rawi for Windows, over Wi-Fi.") },
                            modifier = Modifier.clickable { syncing = true },
                        )
                        if (syncing) SyncDialog(showCodeFirst = true) { syncing = false }
                    }
                    item { Header("Backup") }
                    item { BackupRows() }
                }
                Section.TRACKING -> item { TrackingRows() }
                Section.PRIVACY -> item { LockRows() }
                Section.ABOUT -> {
                    item {
                        ListItem(
                            headlineContent = { Text("Rawi ${BuildConfig.VERSION_NAME}") },
                            supportingContent = {
                                Text("Open source manga, manhwa and manhua reader with AI translation. Works with Tachiyomi and Mihon extensions.")
                            },
                        )
                    }
                    item { AdvancedRows() }
                }
            }
        }
    }
}

private fun LazyListScope.lookRows() {
    item {
        val palette by Rawi.settings.palette.state.collectAsState()
        val dark = isDark()
        LazyRow(contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(Palette.entries.filter { it != Palette.DYNAMIC || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }) { p ->
                ThemeSwatch(p, selected = p == palette, dark = dark) { Rawi.settings.palette.set(p) }
            }
        }
    }
    item {
        val mode by Rawi.settings.themeMode.state.collectAsState()
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(16.dp)) {
            ThemeMode.entries.forEachIndexed { i, m ->
                SegmentedButton(
                    selected = mode == m,
                    onClick = { Rawi.settings.themeMode.set(m) },
                    shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                ) { Text(m.label) }
            }
        }
    }
    item {
        val pureBlack by Rawi.settings.pureBlack.state.collectAsState()
        SwitchRow("Pure black dark theme", "Saves battery on OLED screens", pureBlack) { Rawi.settings.pureBlack.set(it) }
    }
    item { ChoiceRow("Text size", Rawi.settings.textSize, TextSize.entries) { it.label } }
    item {
    }
}

private fun LazyListScope.readerRows() {
    val s = Rawi.settings
    item { Header("Pages") }
    item { ChoiceRow("Reading mode", s.readingMode, ReadingMode.entries) { it.label } }
    item { Note("Page size is kept for each series: pinch the page, or use the slider in the reader's settings.") }
    item {
        ChoiceRow(
            "Sharpen low-quality pages",
            s.sharpen,
            Sharpen.entries,
            note = { if (it == Sharpen.OFF) "" else "Only pages smaller than the screen. Android 13 or newer." },
        ) { it.label }
    }
    item {
        val panels by s.panelByPanel.state.collectAsState()
        SwitchRow(
            "Panel by panel",
            "Page modes zoom into one panel at a time, in reading order. Swipe or tap the sides for the next panel. " +
                "Pages without clear borders between panels show whole.",
            panels,
        ) { s.panelByPanel.set(it) }
    }
    item {
        val book by s.bookTurn.state.collectAsState()
        SwitchRow("Turn pages like a book", "Page modes: the page turns over about its spine as you swipe, instead of sliding.", book) {
            s.bookTurn.set(it)
        }
    }
    item {
        val volume by s.volumeKeys.state.collectAsState()
        SwitchRow("Turn pages with volume buttons", "Volume down for next, up for previous", volume) { s.volumeKeys.set(it) }
    }
    item {
        val speed by s.autoScrollSpeed.state.collectAsState()
        SliderRow("Auto-scroll speed (webtoon, ▶ in the reader's bottom bar)", speed, 20f..300f) { s.autoScrollSpeed.set(it) }
    }
    item { Header("Comparing") }
    item {
        val side by s.compareSideBySide.state.collectAsState()
        SwitchRow(
            "Original next to the translation",
            "Each page shows the original on the left and the translation on the right. Best with the phone sideways.",
            side,
        ) { s.compareSideBySide.set(it) }
    }
    item { Note("The compare button in the reader's top bar also switches to the original pages for a moment.") }
    item { Header("Screen") }
    item {
        val keepOn by s.keepScreenOn.state.collectAsState()
        SwitchRow("Keep screen on while reading", null, keepOn) { s.keepScreenOn.set(it) }
    }
    item {
        val dim by s.dim.state.collectAsState()
        SliderRow("Darken pages", dim, 0f..0.8f) { s.dim.set(it) }
    }
    item {
        val warm by s.warmFilter.state.collectAsState()
        SwitchRow("Warm night filter", "Less blue light for reading at night", warm) { s.warmFilter.set(it) }
    }
}

private fun LazyListScope.translationRows() {
    val s = Rawi.settings
    item {
        val on by s.translateOn.state.collectAsState()
        SwitchRow("Translate pages", "Translate each chapter as you read. Also in the reader's menu.", on) { s.translateOn.set(it) }
    }
    item { ChoiceRow("Translate into", s.translateTarget, TranslateTarget.entries) { it.label } }
    item { ChoiceRow("Comic language", s.translateSource, TranslateSource.entries) { it.label } }
    item { ChoiceRow("Translator", s.translateEngine, TranslateEngine.entries, { it.note }) { it.label } }
    item { ChoiceRow("Bubble font", s.bubbleFont, BubbleFont.entries) { it.label } }
    item {
        val sfx by s.translateSfx.state.collectAsState()
        SwitchRow(
            "Translate sound effects",
            "Big sound words drawn over the art, like BAM or ドン. Off leaves them as drawn.",
            sfx,
        ) { s.translateSfx.set(it) }
    }
    item {
        val engine by s.translateEngine.state.collectAsState()
        HeatNote(engine)
    }
    item { Note("Long-press a translated page to fix its lines. Names and terms for one series: the button on its page.") }
    item { AiRows() }
}

/** The AI translator's service, key and model; shown only when the AI translator is picked. */
@Composable
private fun AiRows() {
    val s = Rawi.settings
    val engine by s.translateEngine.state.collectAsState()
    val provider by s.aiProvider.state.collectAsState()
    if (engine != TranslateEngine.AI) return
    Column {
        Header("AI translator")
        ChoiceRow("AI service", s.aiProvider, AiProvider.entries) { it.label }
        TextRow("API key for ${provider.label}", s.aiKey(provider), hint = "Kept only on this phone", secret = true)
        TextRow("Model", s.aiModel, hint = "Pick one below, or type its id${if (provider == AiProvider.GEMINI) " or name (like Helium)" else ""}. Empty uses ${provider.defaultModel.ifBlank { "the service default" }}")
        AiModelTools()
        if (provider == AiProvider.LOCAL || provider == AiProvider.CUSTOM) {
            TextRow("Server address", s.aiUrl, hint = provider.baseUrl.ifBlank { "https://…/v1" })
        }
        TextRow(
            "Glossary",
            s.glossary,
            hint = "One per line: Name = translation. The AI also learns names per series.",
            singleLine = false,
        )
    }
}

private fun LazyListScope.readAloudRows() {
    val s = Rawi.settings
    item {
        Note(
            "In the reader, the speaker button reads the translated lines of the page aloud in the language you " +
                "translate into. Needs Translate pages on.",
        )
    }
    item { ChoiceRow("Voice speed", s.readAloudSpeed, READ_ALOUD_SPEEDS) { speedName(it) } }
    item {
        val next by s.readAloudNext.state.collectAsState()
        SwitchRow("Go on to the next page", "Off stops after one page", next) { s.readAloudNext.set(it) }
    }
    item {
        val context = LocalContext.current
        ListItem(
            headlineContent = { Text("Phone voices") },
            supportingContent = { Text("Pick the voice engine or add the Arabic voice in Android's text-to-speech settings.") },
            modifier = Modifier.clickable {
                runCatching { context.startActivity(android.content.Intent("com.android.settings.TTS_SETTINGS")) }
                    .onFailure { Toast.makeText(context, "Open Android settings and search for text-to-speech", Toast.LENGTH_LONG).show() }
            },
        )
    }
}

/** A voice speed as a multiple of normal: "1×", "1.25×". */
internal fun speedName(speed: Float): String =
    String.format(java.util.Locale.ROOT, "%.2f", speed).trimEnd('0').trimEnd('.') + "×" + if (speed == 1f) " (normal)" else ""

private fun LazyListScope.downloadRows() {
    val s = Rawi.settings
    item { Header("Downloads") }
    item {
        val translateDownloads by s.translateDownloads.state.collectAsState()
        SwitchRow(
            "Save downloads translated",
            "Uses your Translation settings. Downloaded chapters then read offline with no waiting.",
            translateDownloads,
        ) { s.translateDownloads.set(it) }
    }
    item {
        val autoDownload by s.autoDownload.state.collectAsState()
        SwitchRow(
            "Download new chapters",
            "When the library check finds new chapters of a saved series, download them.",
            autoDownload,
        ) { s.autoDownload.set(it) }
    }
    item { DownloadsRows() }
    item { Header("New chapters") }
    item {
        val context = LocalContext.current
        ChoiceRow(
            "Check library for new chapters",
            s.updateInterval,
            UpdateInterval.entries,
            onChange = { UpdateWorker.schedule(context, it) },
        ) { it.label }
    }
    item {
        val context = LocalContext.current
        ListItem(
            headlineContent = { Text("Check now") },
            supportingContent = { Text("You get a notification when a series in your library has new chapters.") },
            modifier = Modifier.clickable {
                UpdateWorker.checkNow(context)
                Toast.makeText(context, "Checking your library for new chapters…", Toast.LENGTH_SHORT).show()
            },
        )
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun ThemeSwatch(palette: Palette, selected: Boolean, dark: Boolean, onClick: () -> Unit) {
    val colors = palette.scheme(dark, pureBlack = false)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(84.dp).clickable(onClick = onClick)) {
        Box(
            Modifier
                .size(width = 72.dp, height = 104.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.background)
                .border(
                    BorderStroke(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else colors.outlineVariant),
                    RoundedCornerShape(14.dp),
                ),
        ) {
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(colors.primary))
                Box(Modifier.width(30.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(colors.secondaryContainer))
                Box(Modifier.width(38.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(colors.surfaceVariant))
            }
            Box(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).size(18.dp).clip(CircleShape).background(colors.tertiary),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Icon(Icons.Default.Check, null, Modifier.size(12.dp), tint = colors.onTertiary)
            }
        }
        Text(palette.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
internal fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = { Switch(checked, onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
    )
}

@Composable
internal fun <T> ChoiceRow(
    title: String,
    pref: Pref<T>,
    options: List<T>,
    note: ((T) -> String)? = null,
    onChange: (T) -> Unit = {},
    label: (T) -> String,
) {
    val value by pref.state.collectAsState()
    var open by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(label(value)) },
        modifier = Modifier.clickable { open = true },
    )
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                LazyColumn {
                    items(options) { option ->
                        fun pick() {
                            pref.set(option)
                            onChange(option)
                            open = false
                        }
                        Row(
                            Modifier.fillMaxWidth().clickable(onClick = ::pick).padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(option == value, ::pick)
                            Column {
                                Text(label(option))
                                note?.let {
                                    Text(it(option), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ open = false }) { Text("Close") } },
        )
    }
}

@Composable
internal fun TextRow(title: String, pref: Pref<String>, hint: String, secret: Boolean = false, singleLine: Boolean = true) {
    val value by pref.state.collectAsState()
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        OutlinedTextField(
            value, { pref.set(it) },
            Modifier.fillMaxWidth(),
            label = { Text(title) },
            supportingText = { Text(hint) },
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 3,
            visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardOptions = if (secret) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
        )
    }
}

@Composable
private fun DownloadsRows() {
    val queue by Rawi.downloads.queue.collectAsState()
    val done by Rawi.downloads.done.collectAsState()
    var size by remember { mutableStateOf<Long?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(done) { size = withContext(Dispatchers.IO) { Rawi.downloads.sizeBytes() } }
    if (queue.isNotEmpty()) {
        ListItem(
            headlineContent = { Text("${queue.size} chapter(s) waiting to download") },
            supportingContent = { Text("Tap to cancel them all") },
            modifier = Modifier.clickable { Rawi.downloads.cancelAll() },
        )
    }
    ListItem(
        headlineContent = { Text("Downloaded chapters") },
        supportingContent = {
            Text("${done.size} chapter(s)" + (size?.let { " · ${it / (1024 * 1024)} MB" } ?: "") + if (done.isNotEmpty()) " · tap to delete all" else "")
        },
        modifier = Modifier.clickable(enabled = done.isNotEmpty()) { confirmDelete = true },
    )
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete all downloads?") },
            text = { Text("${done.size} chapter(s) will be removed from this phone. You can download them again.") },
            confirmButton = {
                TextButton({
                    Rawi.downloads.deleteAll()
                    confirmDelete = false
                }) { Text("Delete") }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun BackupRows() {
    val context = LocalContext.current
    var restoring by remember { mutableStateOf<android.net.Uri?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        Rawi.scope.launch(Dispatchers.IO) {
            val result = runCatching { context.contentResolver.openOutputStream(uri)!!.use { Backup.write(context, it) } }
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    context,
                    result.fold({ "Backup saved" }, { "Couldn't save the backup: ${it.message}" }),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> restoring = uri }
    ListItem(
        headlineContent = { Text("Save a backup") },
        supportingContent = {
            Text("Library, lists, history, stats, fixed translations and settings in one file. Pick Google Drive in the file picker to keep it online.")
        },
        modifier = Modifier.clickable { save.launch("rawi-backup-${java.time.LocalDate.now()}.json") },
    )
    ListItem(
        headlineContent = { Text("Restore a backup") },
        supportingContent = { Text("Replaces what's on this phone. Missing extensions install again from your repos.") },
        modifier = Modifier.clickable { open.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
    )
    Text(
        "When phone backup is on, Android also saves Rawi's library to your Google account by itself.",
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    restoring?.let { uri ->
        AlertDialog(
            onDismissRequest = { restoring = null },
            title = { Text("Restore this backup?") },
            text = { Text("Your current library, history and settings on this phone are replaced. Rawi restarts afterwards. API keys are kept.") },
            confirmButton = {
                TextButton({
                    restoring = null
                    Rawi.scope.launch(Dispatchers.IO) {
                        val result = runCatching { context.contentResolver.openInputStream(uri)!!.use { Backup.restore(context, it) } }
                        withContext(Dispatchers.Main) {
                            result.onSuccess { (context as? Activity)?.let(Backup::restart) }
                                .onFailure { Toast.makeText(context, "Couldn't restore: ${it.message}", Toast.LENGTH_LONG).show() }
                        }
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton({ restoring = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun TrackingRows() {
    val context = LocalContext.current
    val s = Rawi.settings
    val anilistToken by s.anilistToken.state.collectAsState()
    val malToken by s.malToken.state.collectAsState()
    val anilistId by s.anilistClientId.state.collectAsState()
    val malId by s.malClientId.state.collectAsState()
    for (service in TrackService.entries) {
        val anilist = service == TrackService.ANILIST
        val connected = (if (anilist) anilistToken else malToken).isNotBlank()
        val hasId = (if (anilist) anilistId else malId).isNotBlank()
        ListItem(
            headlineContent = { Text(service.label) },
            supportingContent = {
                Text(
                    when {
                        connected -> "Connected. Chapters you finish are marked read there."
                        hasId -> "Tap to sign in"
                        else -> "Add the client ID below first"
                    },
                )
            },
            trailingContent = { if (connected) TextButton({ Tracking.signOut(service) }) { Text("Disconnect") } },
            modifier = Modifier.clickable(enabled = !connected) {
                if (hasId) Tracking.signIn(context, service)
                else Toast.makeText(context, "Add the ${service.label} client ID first", Toast.LENGTH_SHORT).show()
            },
        )
    }
    // Hidden once Rawi ships with its own registered apps.
    if (ANILIST_CLIENT_ID.isBlank()) {
        TextRow("AniList client ID", s.anilistClientId, hint = "From anilist.co/settings/developer, redirect URL rawi://anilist-auth")
    }
    if (MAL_CLIENT_ID.isBlank()) {
        TextRow("MyAnimeList client ID", s.malClientId, hint = "From myanimelist.net/apiconfig, redirect URL rawi://myanimelist-auth")
    }
    Text(
        "Link a series with the tracking button on its page.",
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun LockRows() {
    val s = Rawi.settings
    val activity = LocalContext.current as? FragmentActivity ?: return
    val lock by s.appLock.state.collectAsState()
    SwitchRow("Lock Rawi", "Ask for fingerprint, face or screen lock when Rawi opens", lock) { on ->
        when {
            !on -> s.appLock.set(false)
            !Auth.available(activity) -> Toast.makeText(activity, "Set a screen lock or fingerprint on your phone first", Toast.LENGTH_LONG).show()
            else -> Auth.authenticate(activity, "Turn on app lock") { s.appLock.set(true) }
        }
    }
    if (lock) ChoiceRow("Lock again", s.lockAfter, LockAfter.entries) { it.label }
    Text(
        "To hide a library list, open the list icon in Library and tap the lock next to it. " +
            "Hidden lists show again after you unlock them with the lock icon in Library.",
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Why the phone got hot before, and what each choice costs. */
@Composable
private fun HeatNote(engine: TranslateEngine) {
    val text = when (engine) {
        TranslateEngine.OFFLINE ->
            "On-phone translation runs on your processor, so long sessions warm the phone. Rawi translates one page " +
                "at a time, rests between pages, and pauses when Android reports the phone is warm."
        else ->
            "Text is found on the phone with a small, fast model; the translating happens on a server. " +
                "This keeps the phone cool. If the phone still warms up, Rawi pauses until it cools."
    }
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Text(text, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
    }
}
