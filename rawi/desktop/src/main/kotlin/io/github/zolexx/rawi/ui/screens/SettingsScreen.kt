package io.github.zolexx.rawi.ui.screens

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import io.github.zolexx.rawi.translate.AiProvider
import io.github.zolexx.rawi.translate.BubbleFont
import io.github.zolexx.rawi.translate.TranslateEngine
import io.github.zolexx.rawi.translate.TranslateSource
import io.github.zolexx.rawi.translate.TranslateTarget
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.PageWidth
import io.github.zolexx.rawi.data.Pref
import io.github.zolexx.rawi.data.ReadingMode
import io.github.zolexx.rawi.data.TextSize
import io.github.zolexx.rawi.data.ThemeMode
import io.github.zolexx.rawi.desktop.dataDir
import io.github.zolexx.rawi.ui.theme.Palette
import io.github.zolexx.rawi.ui.theme.isDark
import io.github.zolexx.rawi.ui.theme.scheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import io.github.zolexx.rawi.ui.ScrollBox
import io.github.zolexx.rawi.data.UI_SCALES
import io.github.zolexx.rawi.data.AUTO_SCROLL_SPEEDS
import kotlin.math.roundToInt
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

const val DESKTOP_VERSION = "0.15-beta"

/** No offline translator on the desktop. */
private val DESKTOP_ENGINES = listOf(TranslateEngine.GOOGLE, TranslateEngine.AI)

private val TranslateEngine.desktopNote: String
    get() = when (this) {
        TranslateEngine.AI -> "Best quality: reads each bubble's picture too, learns names. Needs your key."
        else -> "Fast. No key needed."
    }

/** The pages of Settings, listed on its first page. */
private enum class Section(val title: String, val summary: String) {
    LOOK("Appearance", "Interface size, theme, colors, text size"),
    READER("Reader", "Reading mode, page width, book page turns, panel by panel, auto-scroll, comparing, keys"),
    TRANSLATION("Translation", "Languages, translator, sound effects, AI"),
    READ_ALOUD("Read aloud", "Voice speed, going on to the next page"),
    DOWNLOADS("Downloads", "Saved chapters, new chapters"),
    SYNC("Sync", "This PC and your phone in step"),
    ABOUT("About", "Version, data folder"),
    ;

    val icon: ImageVector
        get() = when (this) {
            LOOK -> PaletteIcon
            READER -> BookIcon
            TRANSLATION -> TranslateIcon
            READ_ALOUD -> VolumeIcon
            DOWNLOADS -> DownloadIcon
            SYNC -> SyncIcon
            ABOUT -> Icons.Default.Info
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    var section by rememberSaveable { mutableStateOf<Section?>(null) }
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
        val list = rememberLazyListState()
        LaunchedEffect(open) { list.scrollToItem(0) }
        ScrollBox(list, Modifier.fillMaxSize()) {
            LazyColumn(Modifier.widthIn(max = 900.dp), state = list, contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 32.dp)) {
                when (open) {
                    null -> items(Section.entries.size) { i ->
                        val page = Section.entries[i]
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
                    Section.SYNC -> item {
                        var syncing by remember { mutableStateOf(false) }
                        ListItem(
                            headlineContent = { Text("Sync with another device") },
                            supportingContent = { Text("Library and reading progress the same on this PC and your phone, over Wi-Fi. Easiest: show the code on the phone and type it here.") },
                            modifier = Modifier.clickable { syncing = true },
                        )
                        if (syncing) SyncDialog(showCodeFirst = false) { syncing = false }
                    }
                    Section.ABOUT -> {
                        item {
                            ListItem(
                                headlineContent = { Text("Rawi for Windows $DESKTOP_VERSION") },
                                supportingContent = {
                                    Text("Open source manga, manhwa and manhua reader with translation. Works with Tachiyomi and Mihon extensions.")
                                },
                            )
                        }
                        item {
                            ListItem(
                                headlineContent = { Text("Open Rawi's data folder") },
                                supportingContent = { Text(dataDir.path) },
                                modifier = Modifier.clickable { runCatching { java.awt.Desktop.getDesktop().open(dataDir.apply { mkdirs() }) } },
                            )
                        }
                        item { AdvancedRows() }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.lookRows() {
    val s = Rawi.settings
    item {
        ChoiceRow("Interface size", s.uiScale, UI_SCALES, note = { if (it == 1f) "Windows' own size" else "" }) {
            "${(it * 100).roundToInt()}%"
        }
    }
    item { Hint("Ctrl + and Ctrl - change it anywhere in the app; Ctrl 0 goes back to 100%.") }
    item {
        val palette by s.palette.state.collectAsState()
        val dark = isDark()
        // Wraps onto more lines instead of scrolling sideways, which a mouse can't do.
        FlowRow(
            Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Palette.entries.forEach { p -> ThemeSwatch(p, p == palette, dark) { s.palette.set(p) } }
        }
    }
    item {
        val mode by s.themeMode.state.collectAsState()
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(16.dp)) {
            ThemeMode.entries.forEachIndexed { i, m ->
                SegmentedButton(mode == m, { s.themeMode.set(m) }, SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size)) { Text(m.label) }
            }
        }
    }
    item {
        val pureBlack by s.pureBlack.state.collectAsState()
        SwitchRow("Pure black dark theme", "For OLED screens", pureBlack) { s.pureBlack.set(it) }
    }
    item { ChoiceRow("Text size", s.textSize, TextSize.entries) { it.label } }
    item {
    }
}

private fun LazyListScope.readerRows() {
    val s = Rawi.settings
    item { Header("Pages") }
    item { ChoiceRow("Reading mode", s.readingMode, ReadingMode.entries) { it.label } }
    item { ChoiceRow("Webtoon page width", s.pageWidth, PageWidth.entries) { it.label } }
    item { Hint("Page size is kept for each series: Ctrl + mouse wheel in the reader, or its - and + buttons.") }
    item {
        ChoiceRow("Sharpen low-quality pages", s.sharpen, Sharpen.entries, note = { if (it == Sharpen.OFF) "" else "Only pages smaller than they are shown" }) {
            it.label
        }
    }
    item {
        val panels by s.panelByPanel.state.collectAsState()
        SwitchRow(
            "Panel by panel",
            "Page modes zoom into one panel at a time, in reading order, before turning the page. " +
                "Pages without clear borders between panels show whole. P in the reader.",
            panels,
        ) { s.panelByPanel.set(it) }
    }
    item {
        val book by s.bookTurn.state.collectAsState()
        SwitchRow("Turn pages like a book", "Page modes: the page turns over about its spine instead of sliding. B in the reader.", book) {
            s.bookTurn.set(it)
        }
    }
    item { Header("Auto-scroll") }
    item { ChoiceRow("Auto-scroll speed", s.autoScrollSpeed, AUTO_SCROLL_SPEEDS) { speedLabel(it) } }
    item { PauseKeyRow(s.autoScrollPauseKey) }
    item { Header("Comparing") }
    item {
        val side by s.compareSideBySide.state.collectAsState()
        SwitchRow(
            "Original next to the translation",
            "Each page shows the original on the left and the translation on the right.",
            side,
        ) { s.compareSideBySide.set(it) }
    }
    item { Header("Keys") }
    item {
        val pauseKey by s.autoScrollPauseKey.state.collectAsState()
        Hint(
            "In the reader: arrow keys, Page Up/Down or Space turn pages, A starts or stops auto-scroll, " +
                "${keyName(pauseKey)} pauses it (tap to pause or go on, hold to pause while held), " +
                "+ and - change its speed, T turns translation on or off, O shows the original pages, " +
                "S puts original and translation side by side, R reads aloud, P reads panel by panel, B turns pages like a book, " +
                "F11 or F goes full screen, Esc goes back.",
        )
    }
}

private fun LazyListScope.translationRows() {
    val s = Rawi.settings
    item {
        val on by s.translateOn.state.collectAsState()
        SwitchRow("Translate pages", "Translate each chapter as you read. Also in the reader's top bar, or press T.", on) {
            s.translateOn.set(it)
        }
    }
    item { ChoiceRow("Translate into", s.translateTarget, TranslateTarget.entries) { it.label } }
    item { ChoiceRow("Comic language", s.translateSource, TranslateSource.entries) { it.label } }
    item { ChoiceRow("Translator", s.translateEngine, DESKTOP_ENGINES, { it.desktopNote }) { it.label } }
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
        Hint(
            "Rawi finds the text on each page on this PC with Tesseract, then the translator you pick translates it. " +
                "Fix a page's lines with Fix text in the reader. Names and terms for one series: the button on its page.",
        )
    }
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
        TextRow("API key for ${provider.label}", s.aiKey(provider), hint = "Kept only on this PC", secret = true)
        TextRow("Model", s.aiModel, hint = "Pick one below, or type its id${if (provider == AiProvider.GEMINI) " or name (like Helium)" else ""}. Empty uses ${provider.defaultModel.ifBlank { "the service default" }}")
        AiModelTools()
        if (provider == AiProvider.LOCAL || provider == AiProvider.CUSTOM) {
            TextRow(
                "Server address", s.aiUrl,
                hint = if (provider == AiProvider.LOCAL) "Empty uses http://localhost:11434/v1 (Ollama on this PC)" else "https://…/v1",
            )
        }
        TextRow(
            "Glossary", s.glossary,
            hint = "One per line: Name = translation. The AI also learns names per series.",
            singleLine = false,
        )
    }
}

private fun LazyListScope.readAloudRows() {
    val s = Rawi.settings
    item {
        Hint(
            "In the reader, the speaker button (or R) reads the translated lines of the page aloud in the language " +
                "you translate into, with a Windows voice. Needs translation on.",
        )
    }
    item { ChoiceRow("Voice speed", s.readAloudSpeed, READ_ALOUD_SPEEDS) { voiceSpeedLabel(it) } }
    item {
        val next by s.readAloudNext.state.collectAsState()
        SwitchRow("Go on to the next page", "Off stops after one page", next) { s.readAloudNext.set(it) }
    }
    item {
        Hint(
            "For Arabic, Windows needs an Arabic voice: Windows Settings, Time & language, Language & region, " +
                "add Arabic, and tick its speech option. English voices come with Windows.",
        )
    }
}

/** A voice speed as a multiple of normal: "1×", "1.25×". */
private fun voiceSpeedLabel(speed: Float): String =
    String.format(java.util.Locale.ROOT, "%.2f", speed).trimEnd('0').trimEnd('.') + "×" + if (speed == 1f) " (normal)" else ""

private fun LazyListScope.downloadRows() {
    val s = Rawi.settings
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
            "Rawi checks your library a minute after it opens and every 6 hours while open, " +
                "and downloads new chapters of saved series.",
            autoDownload,
        ) { s.autoDownload.set(it) }
    }
    item { DownloadsRows() }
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
            supportingContent = { Text("Click to cancel them all") },
            modifier = Modifier.clickable { Rawi.downloads.cancelAll() },
        )
    }
    ListItem(
        headlineContent = { Text("Downloaded chapters") },
        supportingContent = {
            Text("${done.size} chapter(s)" + (size?.let { " · ${it / (1024 * 1024)} MB" } ?: "") + if (done.isNotEmpty()) " · click to delete all" else "")
        },
        modifier = Modifier.clickable(enabled = done.isNotEmpty()) { confirmDelete = true },
    )
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete all downloads?") },
            text = { Text("${done.size} chapter(s) will be removed from this computer. You can download them again.") },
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

/** A key's name as the keyboard shows it: "Space", "P", "Ctrl". */
internal fun keyName(code: Int): String = java.awt.event.KeyEvent.getKeyText(code)

/** Picks the auto-scroll pause key: the next key pressed in the dialog. Esc cancels. */
@Composable
private fun PauseKeyRow(pref: Pref<Int>) {
    val code by pref.state.collectAsState()
    var open by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text("Auto-scroll pause key") },
        supportingContent = { Text(keyName(code)) },
        modifier = Modifier.clickable { open = true },
    )
    if (open) {
        val focus = remember { FocusRequester() }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Press a key") },
            text = {
                Box(
                    Modifier.fillMaxWidth().focusRequester(focus).focusable().onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                        if (e.key != Key.Escape) pref.set(e.key.nativeKeyCode)
                        open = false
                        true
                    },
                ) {
                    Text("Press the key that should pause auto-scroll. Now: ${keyName(code)}. Esc cancels.")
                }
                LaunchedEffect(Unit) { focus.requestFocus() }
            },
            confirmButton = {
                TextButton({
                    pref.set(java.awt.event.KeyEvent.VK_SPACE)
                    open = false
                }) { Text("Use Space") }
            },
            dismissButton = { TextButton({ open = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** An auto-scroll speed as a multiple of the default: "0.5×", "1×", "1.5×". */
internal fun speedLabel(speed: Float): String =
    String.format(java.util.Locale.ROOT, "%.2f", speed / 80f).trimEnd('0').trimEnd('.') + "×"

@Composable
private fun Header(text: String) {
    Text(text, Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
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
                .border(BorderStroke(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else colors.outlineVariant), RoundedCornerShape(14.dp)),
        ) {
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(colors.primary))
                Box(Modifier.width(30.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(colors.secondaryContainer))
                Box(Modifier.width(38.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(colors.surfaceVariant))
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).size(18.dp).clip(CircleShape).background(colors.tertiary), contentAlignment = Alignment.Center) {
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
    label: (T) -> String,
) {
    val value by pref.state.collectAsState()
    var open by remember { mutableStateOf(false) }
    ListItem(headlineContent = { Text(title) }, supportingContent = { Text(label(value)) }, modifier = Modifier.clickable { open = true })
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    options.forEach { option ->
                        fun pick() {
                            pref.set(option)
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
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        )
    }
}
