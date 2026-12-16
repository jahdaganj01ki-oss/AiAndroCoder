package ai.aiandrocoder.ui.providers

import ai.aiandrocoder.core.config.ModelAlias
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Minimal chat to verify a real free-model request end to end through the
 * routing layer (acceptance test for M2).
 */
@Composable
fun TestChatScreen(state: ProvidersUiState, viewModel: ProvidersViewModel) {
    var alias by remember { mutableStateOf(ModelAlias.DEFAULT) }
    var input by remember { mutableStateOf("") }
    val target = state.config.aliases[alias]

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Test-Chat", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Prüft einen echten Request über Router, Failover und Fallback-Kette.",
            style = MaterialTheme.typography.bodySmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModelAlias.entries.forEach { entry ->
                FilterChip(
                    selected = alias == entry,
                    onClick = { alias = entry },
                    label = { Text(entry.name.lowercase()) }
                )
            }
        }
        Text(
            if (target == null) "Für diesen Alias ist noch kein Modell zugewiesen (Modellkatalog → „Als Alias verwenden“)."
            else "Ziel: ${state.config.provider(target.providerId)?.displayName ?: target.providerId} · ${target.modelId}",
            style = MaterialTheme.typography.bodySmall
        )

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.chatHistory) { exchange ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Du: ${exchange.userText}", style = MaterialTheme.typography.bodyMedium)
                        exchange.answer?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        exchange.error?.let {
                            Text("Fehler: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        }
                        exchange.servedBy?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Nachricht") },
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    viewModel.sendTestChat(alias, input)
                    input = ""
                },
                enabled = !state.chatBusy && input.isNotBlank() && target != null
            ) { Text("Senden") }
        }
        if (state.chatBusy) CircularProgressIndicator()
    }
}
