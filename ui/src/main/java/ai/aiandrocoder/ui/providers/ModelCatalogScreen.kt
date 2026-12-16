package ai.aiandrocoder.ui.providers

import ai.aiandrocoder.core.config.ModelAlias
import ai.aiandrocoder.core.llm.ModelInfo
import ai.aiandrocoder.providers.ProviderRegistry
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun ModelCatalogScreen(
    providerId: String,
    state: ProvidersUiState,
    viewModel: ProvidersViewModel,
    onBack: () -> Unit
) {
    val provider = state.config.provider(providerId)
    var freeOnly by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf("") }
    var assignModel by remember { mutableStateOf<ModelInfo?>(null) }

    LaunchedEffect(providerId) {
        provider?.let { viewModel.loadModels(it) }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Modellkatalog", style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = onBack) { Text("Zurück") }
        }
        if (provider == null) {
            Text("Provider nicht gefunden.")
            return@Column
        }
        Text(provider.displayName, style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Modelle durchsuchen") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = freeOnly, onClick = { freeOnly = true }, label = { Text("Nur Free") })
            FilterChip(selected = !freeOnly, onClick = { freeOnly = false }, label = { Text("Alle") })
            OutlinedButton(onClick = { viewModel.loadModels(provider) }) { Text("Neu laden") }
        }
        if (state.loadingModelsFor == providerId) CircularProgressIndicator()
        state.modelsError?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        val models = state.modelsByProvider[providerId].orEmpty()
        val filtered = (if (freeOnly) ProviderRegistry.freeModels(models) else models)
            .filter { search.isBlank() || it.id.contains(search, ignoreCase = true) }
        Text("${filtered.size} von ${models.size} Modellen", style = MaterialTheme.typography.bodySmall)

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.id }) { model ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(model.id, style = MaterialTheme.typography.bodyLarge)
                        val details = buildList {
                            if (model.isFree) add("Free")
                            model.contextLength?.let { add("Kontext $it") }
                            if (model.supportsTools == true) add("Tool-Calling")
                        }.joinToString(" · ")
                        if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodySmall)
                        val assignedAliases = state.config.aliases.filterValues {
                            it.providerId == providerId && it.modelId == model.id
                        }.keys
                        if (assignedAliases.isNotEmpty()) {
                            Text(
                                "Zugewiesen: ${assignedAliases.joinToString { it.name.lowercase() }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Button(onClick = { assignModel = model }) { Text("Als Alias verwenden") }
                    }
                }
            }
        }
    }

    assignModel?.let { model ->
        AlertDialog(
            onDismissRequest = { assignModel = null },
            title = { Text("Alias zuweisen") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(model.id)
                    ModelAlias.entries.forEach { alias ->
                        OutlinedButton(
                            onClick = {
                                viewModel.assignAlias(alias, providerId, model.id)
                                assignModel = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(alias.name.lowercase()) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { assignModel = null }) { Text("Abbrechen") } }
        )
    }
}
