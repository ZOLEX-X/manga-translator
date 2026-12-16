package io.github.zolexx.rawi.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList

/**
 * The source's own filters (genres, status, sort...), drawn from the filter list its extension
 * gives. Filters are changed in place; [onApply] searches with them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheet(filters: FilterList, onReset: () -> Unit, onApply: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Filters", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onReset) { Text("Reset") }
            Spacer(Modifier.width(8.dp))
            Button(onApply) { Text("Apply") }
        }
        if (filters.isEmpty()) {
            Text("This source has no filters.", Modifier.padding(24.dp))
        }
        LazyColumn(Modifier.padding(bottom = 16.dp)) {
            items(filters.list) { FilterRow(it) }
        }
    }
}

@Composable
private fun FilterRow(filter: Filter<*>) {
    when (filter) {
        is Filter.Header -> Text(
            filter.name,
            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        is Filter.Separator -> HorizontalDivider(Modifier.padding(vertical = 8.dp))
        is Filter.CheckBox -> {
            var on by remember(filter) { mutableStateOf(filter.state) }
            fun set(value: Boolean) {
                on = value
                filter.state = value
            }
            Row(
                Modifier.fillMaxWidth().clickable { set(!on) }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(on, ::set)
                Text(filter.name)
            }
        }
        is Filter.TriState -> {
            var state by remember(filter) { mutableIntStateOf(filter.state) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        // Tap cycles: any, only with this, without this.
                        state = (state + 1) % 3
                        filter.state = state
                    }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(22.dp).border(2.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    when (state) {
                        Filter.TriState.STATE_INCLUDE -> Icon(Icons.Default.Check, "Included", tint = MaterialTheme.colorScheme.primary)
                        Filter.TriState.STATE_EXCLUDE -> Icon(Icons.Default.Close, "Excluded", tint = MaterialTheme.colorScheme.error)
                    }
                }
                Text(filter.name, Modifier.padding(start = 16.dp).weight(1f))
                when (state) {
                    Filter.TriState.STATE_INCLUDE -> Text("Only", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Filter.TriState.STATE_EXCLUDE -> Text("Hide", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        is Filter.Text -> {
            var text by remember(filter) { mutableStateOf(filter.state) }
            OutlinedTextField(
                text,
                {
                    text = it
                    filter.state = it
                },
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                label = { Text(filter.name) },
                singleLine = true,
            )
        }
        is Filter.Select<*> -> {
            var index by remember(filter) { mutableIntStateOf(filter.state) }
            var open by remember { mutableStateOf(false) }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(filter.name, Modifier.weight(1f))
                Box {
                    OutlinedButton({ open = true }) {
                        Text(filter.values.getOrNull(index)?.toString().orEmpty(), maxLines = 1)
                        Icon(Icons.Default.KeyboardArrowDown, null)
                    }
                    DropdownMenu(open, { open = false }) {
                        filter.values.forEachIndexed { i, value ->
                            DropdownMenuItem(
                                text = { Text(value.toString()) },
                                onClick = {
                                    index = i
                                    filter.state = i
                                    open = false
                                },
                            )
                        }
                    }
                }
            }
        }
        is Filter.Sort -> {
            var selection by remember(filter) { mutableStateOf(filter.state) }
            var expanded by remember { mutableStateOf(false) }
            GroupHeader(filter.name, expanded) { expanded = !expanded }
            if (expanded) {
                filter.values.forEachIndexed { i, name ->
                    val current = selection?.takeIf { it.index == i }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                // Tapping the chosen order flips its direction.
                                selection = Filter.Sort.Selection(i, if (current != null) !current.ascending else false)
                                filter.state = selection
                            }
                            .padding(horizontal = 32.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(24.dp)) {
                            if (current != null) {
                                Icon(
                                    if (current.ascending) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    if (current.ascending) "Ascending" else "Descending",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Text(name, Modifier.padding(start = 12.dp))
                    }
                }
            }
        }
        is Filter.Group<*> -> {
            var expanded by remember { mutableStateOf(false) }
            GroupHeader(filter.name, expanded) { expanded = !expanded }
            if (expanded) {
                Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    filter.state.forEach { child -> if (child is Filter<*>) FilterRow(child) }
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(name: String, expanded: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, if (expanded) "Collapse" else "Expand")
    }
}
