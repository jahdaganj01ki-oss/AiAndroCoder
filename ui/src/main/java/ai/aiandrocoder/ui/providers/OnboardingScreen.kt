package ai.aiandrocoder.ui.providers

import ai.aiandrocoder.core.config.ModelAlias
import ai.aiandrocoder.core.config.ProviderKind
import ai.aiandrocoder.providers.ProviderRegistry
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/**
 * First-run setup: pick a provider, add the first account, test the
 * connection and choose a default (free) model.
 */
@Composable
fun OnboardingScreen(state: ProvidersUiState, viewModel: ProvidersViewModel) {
    var step by remember { mutableIntStateOf(0) }
    var selectedKind by remember { mutableStateOf(ProviderKind.OPENROUTER) }
    var baseUrl by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }

    val provider = state.config.providers.firstOrNull { it.kind == selectedKind }
    val account = provider?.accounts?.firstOrNull()
    val testResult = account?.let { state.testResults[it.id] }
    val models = provider?.let { state.modelsByProvider[it.id] }.orEmpty()

    LaunchedEffect(provider?.id, testResult?.success) {
        if (provider != null && testResult?.success == true && models.isEmpty()) {
            viewModel.loadModels(provider)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Willkommen bei AiAndroCoder", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Richte deinen ersten KI-Provider ein. Du kannst beliebig viele Accounts pro Provider hinzufügen und später festlegen, wie zwischen ihnen gewechselt wird.",
            style = MaterialTheme.typography.bodyMedium
        )

        when (step) {
            0 -> {
                Text("1. Provider wählen", style = MaterialTheme.typography.titleMedium)
                ProviderRegistry.presets.forEach { preset ->
                    FilterChip(
                        selected = selectedKind == preset.kind,
                        onClick = { selectedKind = preset.kind },
                        label = { Text(preset.displayName) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (selectedKind == ProviderKind.GENERIC_OPENAI) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("Base-URL (z. B. https://api.example.com/v1)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Button(
                    onClick = {
                        viewModel.addProvider(selectedKind, baseUrl)
                        step = 1
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Weiter") }
            }
            1 -> {
                Text("2. Ersten Account anlegen", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Bezeichnung (z. B. Haupt-Account)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API-Key") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Der Key wird nur verschlüsselt auf diesem Gerät gespeichert und nie in Logs oder Commits geschrieben.",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = {
                        provider?.let { viewModel.addAccount(it.id, label, apiKey) }
                        step = 2
                    },
                    enabled = apiKey.isNotBlank() && provider != null,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Account speichern") }
            }
            2 -> {
                Text("3. Verbindung testen", style = MaterialTheme.typography.titleMedium)
                if (provider != null && account != null) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${provider.displayName} · ${account.label}")
                            Text("Key: ${viewModel.maskedKey(account)}", style = MaterialTheme.typography.bodySmall)
                            when {
                                state.testingAccounts.contains(account.id) -> Row {
                                    CircularProgressIndicator()
                                    Text("  Teste …", modifier = Modifier.padding(top = 8.dp))
                                }
                                testResult?.success == true -> Text(
                                    "Verbunden: ${testResult.modelCount} Modelle, ${testResult.latencyMs} ms",
                                    color = MaterialTheme.colorScheme.primary
                                )
                                testResult != null -> Text(
                                    "Fehlgeschlagen: ${testResult.error?.message ?: "unbekannt"}",
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                    Button(
                        onClick = { viewModel.testConnection(provider, account) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Verbindung testen") }
                    if (testResult?.success == true) {
                        Button(onClick = { step = 3 }, modifier = Modifier.fillMaxWidth()) {
                            Text("Weiter zur Modellauswahl")
                        }
                    }
                } else {
                    Text("Account wird gespeichert …")
                }
            }
            else -> {
                Text("4. Standardmodell wählen (Free-Modelle)", style = MaterialTheme.typography.titleMedium)
                if (state.loadingModelsFor != null) {
                    CircularProgressIndicator()
                }
                state.modelsError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                val freeModels = ProviderRegistry.freeModels(models)
                val shown = if (freeModels.isNotEmpty()) freeModels else models
                shown.take(30).forEach { model ->
                    OutlinedButton(
                        onClick = {
                            provider?.let { viewModel.assignAlias(ModelAlias.DEFAULT, it.id, model.id) }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(model.id + if (model.isFree) "  ·  Free" else "")
                    }
                }
                val assigned = state.config.aliases[ModelAlias.DEFAULT]
                if (assigned != null) {
                    Text(
                        "Standardmodell: ${assigned.modelId}. Du kannst es jederzeit im Modellkatalog ändern.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}
