package io.github.zolexx.rawi.ui.screens

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.MangaRef

/** Pick which library lists a series is in. */
@Composable
fun ListPickerDialog(manga: MangaRef, onDismiss: () -> Unit) {
    Rawi.library.state.collectAsState().value
    var chosen by remember { mutableStateOf(Rawi.library.listsOf(manga)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to lists") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Rawi.library.lists.forEach { name ->
                    Row(
                        Modifier.fillMaxWidth().clickable { chosen = if (name in chosen) chosen - name else chosen + name },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(name in chosen, { chosen = if (it) chosen + name else chosen - name })
                        Text(name)
                    }
                }
                NewListField { name ->
                    Rawi.library.addList(name)
                    chosen = chosen + name.trim()
                }
            }
        },
        confirmButton = {
            TextButton({
                Rawi.library.setLists(manga, chosen.filter { it in Rawi.library.lists }.toSet())
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                TextButton({
                    Rawi.library.toggle(manga)
                    onDismiss()
                }) { Text("Remove from library", color = MaterialTheme.colorScheme.error) }
                TextButton(onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** Add, rename and delete library lists. */
@Composable
fun ListsEditorDialog(onDismiss: () -> Unit) {
    Rawi.library.state.collectAsState().value
    var editing by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Library lists") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Long-press or right-click a series in the library to put it in lists or remove it. A list with a lit lock is hidden until you unlock it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Rawi.library.lists.forEach { name ->
                    if (editing == name) {
                        OutlinedTextField(
                            text, { text = it },
                            Modifier.fillMaxWidth(),
                            singleLine = true,
                            trailingIcon = {
                                IconButton({
                                    Rawi.library.renameList(name, text)
                                    editing = null
                                }) { Icon(Icons.Default.Check, "Save name") }
                            },
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f))
                            val hidden = Rawi.library.isListHidden(name)
                            IconButton({ Rawi.library.setListHidden(name, !hidden) }) {
                                Icon(
                                    Icons.Default.Lock,
                                    if (hidden) "Show $name" else "Hide $name",
                                    tint = if (hidden) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                            IconButton({ editing = name; text = name }) { Icon(Icons.Default.Edit, "Rename $name") }
                            IconButton({ Rawi.library.deleteList(name) }) { Icon(Icons.Default.Delete, "Delete $name") }
                        }
                    }
                }
                NewListField { Rawi.library.addList(it) }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Done") } },
    )
}

@Composable
private fun NewListField(onAdd: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    fun add() {
        if (name.isNotBlank()) onAdd(name)
        name = ""
    }
    OutlinedTextField(
        name, { name = it },
        Modifier.fillMaxWidth().padding(top = 8.dp),
        label = { Text("New list") },
        singleLine = true,
        trailingIcon = { IconButton(::add, enabled = name.isNotBlank()) { Icon(Icons.Default.Add, "Add list") } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { add() }),
    )
}

/** Asks before saving [manga] when [twins], series with the same or a close name, are already in the library. */
@Composable
fun AlreadySavedDialog(manga: MangaRef, twins: List<MangaRef>, onAdd: () -> Unit, onReplace: () -> Unit, onDismiss: () -> Unit) {
    fun from(m: MangaRef) = Rawi.extensions.source(m.sourceId)?.name ?: "a source that isn't installed"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Already in your library") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                twins.forEach { Text("“${it.title}” from ${from(it)}", fontWeight = FontWeight.SemiBold) }
                Text(
                    "Add “${manga.title}” from ${from(manga)} too, or replace " +
                        (if (twins.size == 1) "it" else "them") + " with this one? Replacing keeps the lists.",
                )
            }
        },
        confirmButton = { TextButton(onAdd) { Text("Add anyway") } },
        dismissButton = {
            Row {
                TextButton(onReplace) { Text("Replace", color = MaterialTheme.colorScheme.error) }
                TextButton(onDismiss) { Text("Cancel") }
            }
        },
    )
}
