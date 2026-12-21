package io.github.zolexx.rawi.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.zolexx.rawi.data.Sync
import io.github.zolexx.rawi.data.SyncResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference

/**
 * Syncs with another device on the same network: one shows a code, the other types it.
 * [showCodeFirst] picks which side this device starts on.
 */
@Composable
fun SyncDialog(showCodeFirst: Boolean, onDismiss: () -> Unit) {
    var showCode by remember { mutableStateOf(showCodeFirst) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sync with another device") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Open this on both devices, on the same Wi-Fi. Library, lists, reading progress, read chapters, history, " +
                        "names & terms and fixed translations are merged, and missing sources install. Settings and API keys stay on each device.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(showCode, { showCode = true }, { Text("Show a code") })
                    FilterChip(!showCode, { showCode = false }, { Text("Enter a code") })
                }
                if (showCode) ShowCode() else EnterCode()
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Done") } },
    )
}

private fun resultText(result: SyncResult) =
    "Synced with ${result.device}. ${result.seriesSaved} series in your library." +
        if (result.newExtensions > 0) " Getting ${result.newExtensions} missing source(s) from your repos." else ""

/** Waits for the other device while the code shows; stops when the dialog closes. */
@Composable
private fun ShowCode() {
    val code = remember { Sync.newCode() }
    val addresses = remember { Sync.localAddresses() }
    var status by remember { mutableStateOf("Waiting for the other device…") }
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) {
        val server = AtomicReference<ServerSocket?>()
        val job = scope.launch(Dispatchers.IO) {
            val s = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(Sync.PORT)) } }
                .getOrElse {
                    status = "Couldn't wait for the other device: ${it.message}"
                    return@launch
                }
            server.set(s)
            // The dialog may have closed while the socket opened.
            if (!isActive) return@launch s.close()
            runCatching {
                Sync.host(s, code) { result -> status = result.fold(::resultText) { "Sync failed: ${it.message}" } }
            }.onFailure { status = "${it.message}. Close this and open it again for a new code." }
        }
        onDispose {
            job.cancel()
            server.get()?.close()
        }
    }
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
        Text(status, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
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
                    status = runCatching { Sync.join(code, address) }.fold(::resultText) { it.message ?: "Sync failed" }
                    busy = false
                }
            },
            enabled = code.length == 6 && !busy,
        ) { Text("Sync") }
        status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}
