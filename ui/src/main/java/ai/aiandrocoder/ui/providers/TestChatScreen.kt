package ai.aiandrocoder.ui.providers

import ai.aiandrocoder.core.config.ModelAlias
import ai.aiandrocoder.ui.components.MonoChip
import ai.aiandrocoder.ui.components.StatusBadge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/**
 * Session chat: header with alias/model/status chips, message stream with
 * served-by footers, composer at the bottom. Verifies a real free-model
 * request end to end through the routing layer.
 */
@Composable
fun TestChatScreen(state: ProvidersUiState, viewModel: ProvidersViewModel, onBack: () -> Unit) {
    var alias by remember { mutableStateOf(ModelAlias.DEFAULT) }
    var input by remember { mutableStateOf("") }
    val target = state.config.aliases[alias]
    val requestCount = state.requestLog.size

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Zurück")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Test-Session", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (target == null) "Kein Modell zugewiesen"
                    else "${state.config.provider(target.providerId)?.displayName ?: target.providerId} · ${target.modelId}",
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusBadge(
                if (state.chatBusy) "Läuft" else "Bereit",
                MaterialTheme.colorScheme.primary
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ModelAlias.entries.forEach { entry ->
                FilterChip(
                    selected = alias == entry,
                    onClick = { alias = entry },
                    label = { Text(entry.name.lowercase()) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val strategy = target?.let { state.config.provider(it.providerId) }
                ?.let { state.config.effectiveStrategy(alias, it) }
                ?: state.config.routing.globalStrategy
            MonoChip("Strategie: ${strategyLabel(strategy)}")
            MonoChip("$requestCount Requests")
            if (state.chatBusy) MonoChip("Anfrage läuft …", highlighted = true)
        }
        if (target == null) {
            Text(
                "Für diesen Alias ist noch kein Modell zugewiesen (Provider → Modelle → „Als Alias verwenden“).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.chatHistory) { exchange ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "DU",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(exchange.userText, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    exchange.answer?.let { answer ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                                .padding(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "AGENT",
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(answer, style = MaterialTheme.typography.bodyMedium)
                                exchange.servedBy?.let {
                                    Text(
                                        it,
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                    exchange.error?.let {
                        Text(
                            "Fehler: $it",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Nachricht an den Agenten") },
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    viewModel.sendTestChat(alias, input)
                    input = ""
                },
                enabled = !state.chatBusy && input.isNotBlank() && target != null
            ) {
                Icon(Icons.Filled.Send, contentDescription = "Senden")
            }
        }
        if (state.chatBusy) CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    }
}
