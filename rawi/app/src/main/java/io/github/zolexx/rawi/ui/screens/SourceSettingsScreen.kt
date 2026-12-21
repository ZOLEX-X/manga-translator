package io.github.zolexx.rawi.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.TwoStatePreference
import eu.kanade.tachiyomi.source.ConfigurableSource
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.ui.LocalNav
import io.github.zolexx.rawi.ui.Message
import io.github.zolexx.rawi.ui.ScrollBox
import io.github.zolexx.rawi.ui.sourcePreferenceScreen

/** Every setting of a group, depth first; categories stay in the list as headers. */
private fun PreferenceGroup.flatten(): List<Preference> = (0 until preferenceCount).flatMap { i ->
    val p = getPreference(i)
    if (p is PreferenceGroup) listOf(p) + p.flatten() else listOf(p)
}

/**
 * A source's own settings (mirror, image quality, language, login…), as its extension describes
 * them. Values go to the source's preferences, where the extension reads them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceSettingsScreen(sourceId: Long) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val source = Rawi.extensions.source(sourceId) as? ConfigurableSource
    val screen = remember(source) { source?.let { runCatching { sourcePreferenceScreen(context, it) } } }
    // Bumped after every change, so rows read their values again.
    var version by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Preference?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(source?.name?.let { "$it settings" } ?: "Source settings") },
                navigationIcon = { IconButton({ nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        val prefs = screen?.getOrNull()?.flatten()?.filter { it.isVisible }
        when {
            source == null -> Message("No settings", "This source has no settings of its own.", Modifier.padding(padding).fillMaxSize())
            prefs == null -> Message(
                "Couldn't load the settings",
                screen?.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName },
                Modifier.padding(padding).fillMaxSize(),
            )
            else -> key(version) {
                val list = rememberLazyListState()
                ScrollBox(list, Modifier.padding(padding)) {
                    LazyColumn(state = list, contentPadding = PaddingValues(bottom = 16.dp)) {
                        items(prefs) { p -> PreferenceRow(p, onEdit = { editing = p }, onChanged = { version++ }) }
                        item {
                            Text(
                                "Some changes take effect after you restart Rawi.",
                                Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
    editing?.let { p ->
        PreferenceDialog(p, onDone = {
            editing = null
            version++
        })
    }
}

/** A list setting's summary: "%s" stands for the chosen entry, as on Android. */
private fun summaryOf(p: Preference): String? {
    val summary = p.summary?.toString()
    return when (p) {
        is TwoStatePreference -> (if (p.isChecked) p.summaryOn else p.summaryOff)?.toString() ?: summary
        is ListPreference -> {
            val entry = p.entries?.getOrNull(p.findIndexOfValue(p.value))?.toString()
            if (summary == null) entry else summary.replace("%s", entry.orEmpty())
        }
        is MultiSelectListPreference -> summary ?: p.values.orEmpty().joinToString(", ").ifEmpty { null }
        is EditTextPreference -> summary ?: p.text
        else -> summary
    }
}

@Composable
private fun PreferenceRow(p: Preference, onEdit: () -> Unit, onChanged: () -> Unit) {
    if (p is PreferenceCategory) {
        p.title?.let {
            Text(
                it.toString(),
                Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        return
    }
    val enabled = p.isEnabled
    val click: () -> Unit = when (p) {
        is TwoStatePreference -> {
            {
                val next = !p.isChecked
                if (p.callChangeListener(next)) p.isChecked = next
                onChanged()
            }
        }
        is ListPreference, is MultiSelectListPreference, is EditTextPreference -> onEdit
        else -> {
            {
                p.onPreferenceClickListener?.onPreferenceClick(p)
                onChanged()
            }
        }
    }
    ListItem(
        headlineContent = { Text(p.title?.toString() ?: p.key.orEmpty()) },
        supportingContent = summaryOf(p)?.let { { Text(it) } },
        trailingContent = (p as? TwoStatePreference)?.let { { Switch(it.isChecked, { click() }, enabled = enabled) } },
        modifier = Modifier.alpha(if (enabled) 1f else 0.5f).clickable(enabled = enabled, onClick = click),
    )
}

@Composable
private fun PreferenceDialog(p: Preference, onDone: () -> Unit) {
    val title = ((p as? androidx.preference.DialogPreference)?.dialogTitle ?: p.title)?.toString().orEmpty()
    when (p) {
        is ListPreference -> {
            val entries = p.entries.orEmpty()
            val values = p.entryValues.orEmpty()
            AlertDialog(
                onDismissRequest = onDone,
                title = { Text(title) },
                text = {
                    val list = rememberLazyListState()
                    ScrollBox(list, Modifier.heightIn(max = 420.dp)) {
                        LazyColumn(state = list) {
                            items(entries.indices.toList()) { i ->
                                val value = values.getOrNull(i)?.toString()
                                fun pick() {
                                    if (value != null && p.callChangeListener(value)) p.value = value
                                    onDone()
                                }
                                Row(Modifier.fillMaxWidth().clickable { pick() }, verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(value == p.value, { pick() })
                                    Text(entries[i].toString())
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onDone) { Text("Cancel") } },
            )
        }
        is MultiSelectListPreference -> {
            val entries = p.entries.orEmpty()
            val values = p.entryValues.orEmpty().map { it.toString() }
            var picked by remember { mutableStateOf(p.values.orEmpty().toSet()) }
            AlertDialog(
                onDismissRequest = onDone,
                title = { Text(title) },
                text = {
                    val list = rememberLazyListState()
                    ScrollBox(list, Modifier.heightIn(max = 420.dp)) {
                        LazyColumn(state = list) {
                            items(entries.indices.toList()) { i ->
                                val value = values.getOrNull(i) ?: return@items
                                Row(
                                    Modifier.fillMaxWidth().clickable { picked = if (value in picked) picked - value else picked + value },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(value in picked, null)
                                    Text(entries[i].toString())
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton({
                        if (p.callChangeListener(picked)) p.values = picked
                        onDone()
                    }) { Text("Save") }
                },
                dismissButton = { TextButton(onDone) { Text("Cancel") } },
            )
        }
        is EditTextPreference -> {
            var text by remember { mutableStateOf(p.text.orEmpty()) }
            AlertDialog(
                onDismissRequest = onDone,
                title = { Text(title) },
                text = {
                    Column {
                        p.dialogMessage?.let { Text(it.toString(), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall) }
                        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth())
                    }
                },
                confirmButton = {
                    TextButton({
                        if (p.callChangeListener(text)) p.text = text
                        onDone()
                    }) { Text("Save") }
                },
                dismissButton = { TextButton(onDone) { Text("Cancel") } },
            )
        }
        else -> onDone()
    }
}
