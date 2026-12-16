package ai.aiandrocoder.ui.providers

import ai.aiandrocoder.core.config.AccountConfig
import ai.aiandrocoder.core.config.ProviderConfig
import ai.aiandrocoder.core.config.ProviderKind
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun ProvidersScreen(
    state: ProvidersUiState,
    viewModel: ProvidersViewModel,
    onOpenModels: (String) -> Unit
) {
    var showAddProvider by remember { mutableStateOf(false) }
    var addAccountFor by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Provider & Accounts", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Jeder Provider kann beliebig viele Accounts haben. Keys bleiben verschlüsselt auf dem Gerät.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        items(state.config.providers, key = { it.id }) { provider ->
            ProviderCard(
                provider = provider,
                state = state,
                viewModel = viewModel,
                onAddAccount = { addAccountFor = provider.id },
                onOpenModels = { onOpenModels(provider.id) }
            )
        }
        item {
            Button(onClick = { showAddProvider = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Provider hinzufügen")
            }
        }
    }

    if (showAddProvider) {
        AddProviderDialog(
            onDismiss = { showAddProvider = false },
            onConfirm = { kind, baseUrl ->
                viewModel.addProvider(kind, baseUrl)
                showAddProvider = false
            }
        )
    }
    addAccountFor?.let { providerId ->
        AddAccountDialog(
            onDismiss = { addAccountFor = null },
            onConfirm = { label, key, weight ->
                viewModel.addAccount(providerId, label, key, weight)
                addAccountFor = null
            }
        )
    }
}

@Composable
private fun ProviderCard(
    provider: ProviderConfig,
    state: ProvidersUiState,
    viewModel: ProvidersViewModel,
    onAddAccount: () -> Unit,
    onOpenModels: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(provider.displayName, style = MaterialTheme.typography.titleMedium)
                    Text(provider.baseUrl, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { viewModel.deleteProvider(provider.id) }) { Text("Löschen") }
            }
            if (provider.accounts.isEmpty()) {
                Text("Noch keine Accounts.", style = MaterialTheme.typography.bodyMedium)
            }
            provider.accounts.forEach { account ->
                AccountRow(provider, account, state, viewModel)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onAddAccount) { Text("Account hinzufügen") }
                OutlinedButton(onClick = onOpenModels) { Text("Modelle") }
            }
        }
    }
}

@Composable
private fun AccountRow(
    provider: ProviderConfig,
    account: AccountConfig,
    state: ProvidersUiState,
    viewModel: ProvidersViewModel
) {
    val testResult = state.testResults[account.id]
    val accountState = state.accountStates[account.id]
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(account.label, style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Key ${viewModel.maskedKey(account)} · Gewichtung ${account.weight}",
                    style = MaterialTheme.typography.bodySmall
                )
                accountState?.let {
                    Text(
                        "Anfragen ${it.requestCount} · Fehler ${it.errorCount} · Rate-Limits ${it.rateLimitCount}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Switch(
                checked = account.enabled,
                onCheckedChange = { viewModel.setAccountEnabled(provider.id, account.id, it) }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { viewModel.testConnection(provider, account) }) {
                Text("Testen")
            }
            TextButton(onClick = { viewModel.deleteAccount(provider.id, account.id) }) { Text("Entfernen") }
            if (state.testingAccounts.contains(account.id)) CircularProgressIndicator()
            testResult?.let { result ->
                Text(
                    if (result.success) "OK · ${result.modelCount} Modelle · ${result.latencyMs} ms"
                    else "Fehler: ${result.error?.message ?: "unbekannt"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (result.success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun AddProviderDialog(onDismiss: () -> Unit, onConfirm: (ProviderKind, String?) -> Unit) {
    var kind by remember { mutableStateOf(ProviderKind.OPENROUTER) }
    var baseUrl by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Provider hinzufügen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProviderRegistry.presets.forEach { preset ->
                    FilterChip(
                        selected = kind == preset.kind,
                        onClick = { kind = preset.kind },
                        label = { Text(preset.displayName) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (kind == ProviderKind.GENERIC_OPENAI) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("Base-URL") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(kind, baseUrl) },
                enabled = kind != ProviderKind.GENERIC_OPENAI || baseUrl.isNotBlank()
            ) { Text("Hinzufügen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

@Composable
private fun AddAccountDialog(onDismiss: () -> Unit, onConfirm: (String, String, Int) -> Unit) {
    var label by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var weight by remember { mutableStateOf(AccountConfig.DEFAULT_WEIGHT.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Account hinzufügen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Bezeichnung") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API-Key") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = weight,
                    onValueChange = { weight = it.filter { c -> c.isDigit() } },
                    label = { Text("Gewichtung (Standard 100)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Der Key wird nur verschlüsselt auf diesem Gerät gespeichert.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(label, apiKey, weight.toIntOrNull() ?: AccountConfig.DEFAULT_WEIGHT) },
                enabled = apiKey.isNotBlank()
            ) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}
