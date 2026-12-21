package io.github.zolexx.rawi.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.Sync
import io.github.zolexx.rawi.data.SyncWhat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Syncs with other devices on the same network. A device is paired once with a code (one shows it,
 * the other types it) and then syncs with one tap. [showCodeFirst] picks which side pairing starts on.
 */
@Composable
fun SyncDialog(showCodeFirst: Boolean, onDismiss: () -> Unit) {
    val peersJson by Rawi.settings.syncPeers.state.collectAsState()
    val peers = remember(peersJson) { Sync.peers }
    val what by Rawi.settings.syncWhat.state.collectAsState()
    val last by Sync.last.collectAsState()
    val installing by Sync.installing.collectAsState()
    var pairing by remember { mutableStateOf(peers.isEmpty()) }
    var showCode by remember { mutableStateOf(showCodeFirst) }
    var busy by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var known by remember { mutableStateOf(peers.map { it.token }.toSet()) }
    val scope = rememberCoroutineScope()
    // A new device just paired: show it in the list and fold the pairing part away.
    LaunchedEffect(peers) {
        if (peers.any { it.token !in known }) {
            pairing = false
            known = peers.map { it.token }.toSet()
        }
    }
    LaunchedEffect(last) { if (last != null) failure = null }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sync with another device") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("What to sync", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SyncWhat.entries.forEach { option ->
                        FilterChip(what == option, { Rawi.settings.syncWhat.set(option) }, { Text(option.label) })
                    }
                }
                Text(
                    if (what == SyncWhat.EVERYTHING) {
                        "Library, lists, reading progress, read chapters, history, names & terms, fixed translations and your sources."
                    } else {
                        "Library, lists, reading progress, read chapters and history. Sources and translation fixes stay on each device."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (peers.isNotEmpty()) {
                    Text("Paired devices", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall)
                    peers.forEach { peer ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(peer.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            TextButton(
                                {
                                    busy = peer.token
                                    failure = null
                                    scope.launch {
                                        runCatching { Sync.syncWith(peer) }.onFailure { failure = it.message ?: "Sync failed" }
                                        busy = null
                                    }
                                },
                                enabled = busy == null,
                            ) { Text(if (busy == peer.token) "Syncing…" else "Sync now") }
                            TextButton({ Sync.forget(peer) }, enabled = busy == null) { Text("Forget") }
                        }
                    }
                    Text(
                        "Paired devices also sync by themselves when Rawi opens and the other one is on the same Wi-Fi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                (failure ?: last)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                installing?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

                if (pairing) {
                    Text("Pair a new device", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Open this on both devices, on the same Wi-Fi. You only do this once per device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(showCode, { showCode = true }, { Text("Show a code") })
                        FilterChip(!showCode, { showCode = false }, { Text("Enter a code") })
                    }
                    if (showCode) ShowCode() else EnterCode()
                } else {
                    TextButton({ pairing = true }) { Text("Pair a new device") }
                }

                Text(
                    "Settings and API keys stay on each device. If Windows asks whether to let Rawi on the network, allow private networks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Done") } },
    )
}

/** Lets the other device pair while the code shows; the code stops working when this closes. */
@Composable
private fun ShowCode() {
    val code = remember { Sync.newCode() }
    val addresses = remember { Sync.localAddresses() }
    var status by remember { mutableStateOf("Waiting for the other device…") }
    LaunchedEffect(Unit) {
        val problem = withContext(Dispatchers.IO) { Sync.listen() }
        if (problem != null) status = problem else Sync.showCode(code)
    }
    DisposableEffect(Unit) { onDispose { Sync.hideCode() } }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Type this code on the other device:", style = MaterialTheme.typography.bodyMedium)
        Text(code.chunked(3).joinToString(" "), fontSize = 36.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        if (addresses.isNotEmpty()) {
            Text(
                "This device: ${addresses.joinToString(", ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(status, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun EnterCode() {
    var code by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            code, { code = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(),
            label = { Text("Code shown on the other device") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        OutlinedTextField(
            address, { address = it }, Modifier.fillMaxWidth(),
            label = { Text("Its address (only if it isn't found)") }, singleLine = true,
        )
        Button(
            {
                busy = true
                status = if (address.isBlank()) "Looking for the other device…" else "Connecting…"
                scope.launch {
                    status = runCatching { Sync.pair(code, address) }.fold({ null }) { it.message ?: "Sync failed" }
                    busy = false
                }
            },
            enabled = code.length == 6 && !busy,
        ) { Text("Pair and sync") }
        status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}
