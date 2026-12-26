package io.github.zolexx.rawi.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.zolexx.rawi.Rawi

/**
 * Settings > About > Advanced. Holds the 18+ and mixed sources switch, kept out of the way on
 * purpose, and turning it on needs the warning accepted first.
 */
@Composable
fun AdvancedRows() {
    var open by rememberSaveable { mutableStateOf(false) }
    val adult by Rawi.settings.adultSources.state.collectAsState()
    var warning by remember { mutableStateOf(false) }
    Column {
        ListItem(
            headlineContent = { Text("Advanced") },
            trailingContent = { Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null) },
            modifier = Modifier.clickable { open = !open },
        )
        if (open) {
            ListItem(
                headlineContent = { Text("18+ and mixed sources") },
                supportingContent = { Text("Sources with adult or mixed content, and their series. Off unless you turn it on.") },
                trailingContent = {
                    Switch(adult, { on -> if (on) warning = true else Rawi.settings.adultSources.set(false) })
                },
            )
        }
    }
    if (warning) {
        AlertDialog(
            onDismissRequest = { warning = false },
            icon = { Icon(Icons.Default.Warning, null) },
            title = { Text("Before you turn this on") },
            text = {
                Text(
                    "18+ and mixed sources can show sexual, violent or other adult content. They are made by other people, " +
                        "not by Rawi, and Rawi doesn't check what they show.\n\n" +
                        "You alone are responsible for what you open, read or watch with them, and for following the law where " +
                        "you live. Rawi and its developer take no responsibility for it.\n\n" +
                        "Only continue if you are 18 or older.",
                )
            },
            confirmButton = {
                TextButton({
                    Rawi.settings.adultSources.set(true)
                    warning = false
                }) { Text("I'm 18+ and I accept") }
            },
            dismissButton = { TextButton({ warning = false }) { Text("Cancel") } },
        )
    }
}
