package io.github.zolexx.rawi.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.translate.AiModels
import io.github.zolexx.rawi.translate.AiPrompt
import io.github.zolexx.rawi.translate.AiTranslator
import io.github.zolexx.rawi.translate.BubbleInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Under the AI model field: a list of the service's models to pick from (so nobody has to guess an id),
 * and a test that translates one line with the key and model as set, showing the service's answer or reason.
 */
@Composable
fun AiModelTools() {
    val s = Rawi.settings
    val provider by s.aiProvider.state.collectAsState()
    val model by s.aiModel.state.collectAsState()
    val scope = rememberCoroutineScope()
    var models by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember(provider, model) { mutableStateOf<String?>(null) }
    // shortcut: on Windows the "Ollama on your PC" list uses the phone's default address unless one is typed.
    fun base() = s.aiUrl.get()
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                {
                    busy = true
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { AiModels.list(Rawi.network.client, provider, s.aiKey(provider).get().trim(), base()) }
                        }.onSuccess { models = it }.onFailure { result = "Couldn't get the list: ${it.message}" }
                        busy = false
                    }
                },
                enabled = !busy,
            ) { Text("Choose a model") }
            OutlinedButton(
                {
                    busy = true
                    result = "Testing…"
                    scope.launch {
                        val id = AiPrompt.modelId(provider, model)
                        val started = System.currentTimeMillis()
                        result = runCatching {
                            val translator = AiTranslator(
                                Rawi.network.client, provider, s.aiKey(provider).get().trim(), model, base(),
                                s.translateTarget.get().englishName, null, emptyMap(),
                            )
                            withContext(Dispatchers.IO) { translator.translate(listOf(BubbleInput("Where do you think you're going?")), "en", s.translateTarget.get().code) }
                        }.fold(
                            { "Works with $id (answered in ${(System.currentTimeMillis() - started + 500) / 1000} s):\n${it.firstOrNull().orEmpty()}" },
                            { "Doesn't work with $id: ${it.message}" },
                        )
                        busy = false
                    }
                },
                enabled = !busy,
            ) { Text("Test") }
        }
        result?.let { Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall) }
    }
    models?.let { list ->
        AlertDialog(
            onDismissRequest = { models = null },
            title = { Text("Models of ${provider.label}") },
            text = {
                if (list.isEmpty()) {
                    Text("This service listed no models for translating text.")
                } else {
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(list) { (id, name) ->
                            ListItem(
                                headlineContent = { Text(name) },
                                supportingContent = if (name != id) ({ Text(id) }) else null,
                                modifier = Modifier.clickable {
                                    s.aiModel.set(id)
                                    models = null
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton({ models = null }) { Text("Close") } },
        )
    }
}
