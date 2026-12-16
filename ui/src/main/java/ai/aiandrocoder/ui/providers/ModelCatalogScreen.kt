package ai.aiandrocoder.ui.providers

import ai.aiandrocoder.core.config.ModelAlias
import ai.aiandrocoder.core.llm.ModelInfo
import ai.aiandrocoder.providers.ProviderRegistry
import ai.aiandrocoder.ui.components.MonoChip
import ai.aiandrocoder.ui.components.PanelCard
import ai.aiandrocoder.ui.components.StatusBadge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Zurück")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Modellkatalog", style = MaterialTheme.typography.titleMedium)
                provider?.let {
                    Text(
                        it.displayName,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (provider != null) {
                IconButton(onClick = { viewModel.loadModels(provider) }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Neu laden")
                }
            }
        }
        if (provider == null) {
            Text("Provider nicht gefunden.")
            return@Column
        }
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Modelle durchsuchen") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = freeOnly, onClick = { freeOnly = true }, label = { Text("Nur Free") })
            FilterChip(selected = !freeOnly, onClick = { freeOnly = false }, label = { Text("Alle") })
        }
        if (state.loadingModelsFor == providerId) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        state.modelsError?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        val models = state.modelsByProvider[providerId].orEmpty()
        val filtered = (if (freeOnly) ProviderRegistry.freeModels(models) else models)
            .filter { search.isBlank() || it.id.contains(search, ignoreCase = true) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MonoChip("${filtered.size} von ${models.size} Modellen", highlighted = filtered.isNotEmpty())
            if (freeOnly && models.isNotEmpty() && filtered.isEmpty()) {
                MonoChip("Keine Free-Modelle erkannt — „Alle“ zeigt den Katalog")
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.id }) { model ->
                PanelCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            model.id,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f)
                        )
                        if (model.isFree) StatusBadge("Free", MaterialTheme.colorScheme.primary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        model.contextLength?.let { MonoChip("Kontext $it") }
                        if (model.supportsTools == true) MonoChip("Tool-Calling")
                    }
                    val assignedAliases = state.config.aliases.filterValues {
                        it.providerId == providerId && it.modelId == model.id
                    }.keys
                    if (assignedAliases.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            assignedAliases.forEach { alias ->
                                StatusBadge(alias.name.lowercase(), MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    Button(onClick = { assignModel = model }, modifier = Modifier.fillMaxWidth()) {
                        Text("Als Alias verwenden")
                    }
                }
            }
        }
    }

    assignModel?.let { model ->
        AlertDialog(
            onDismissRequest = { assignModel = null },
            title = { Text("Alias zuweisen", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        model.id,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelMedium
                    )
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
