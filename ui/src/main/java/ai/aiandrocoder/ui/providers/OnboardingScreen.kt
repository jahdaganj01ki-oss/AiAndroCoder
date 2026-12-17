package ai.aiandrocoder.ui.providers

import ai.aiandrocoder.core.config.ModelAlias
import ai.aiandrocoder.core.config.ProviderKind
import ai.aiandrocoder.providers.ProviderRegistry
import ai.aiandrocoder.ui.components.InitialAvatar
import ai.aiandrocoder.ui.components.MonoChip
import ai.aiandrocoder.ui.components.PanelCard
import ai.aiandrocoder.ui.components.SectionHeader
import ai.aiandrocoder.ui.components.StatusBadge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/**
 * First-run setup in four steps: provider, account, connection test,
 * default model. Styled like the rest of the app: panels, badges, mono.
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
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("AiAndroCoder", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Dein KI-Coder auf dem Handy. Richte den ersten Provider ein — Accounts und Wechselregeln kannst du jederzeit erweitern.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Provider", "Account", "Test", "Modell").forEachIndexed { index, name ->
                MonoChip("${index + 1} $name", highlighted = index == step)
            }
        }

        when (step) {
            0 -> {
                SectionHeader("Provider wählen")
                ProviderRegistry.presets.forEach { preset ->
                    val selected = selectedKind == preset.kind
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { selectedKind = preset.kind },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(
                            if (selected) 2.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            InitialAvatar(preset.displayName.take(1))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(preset.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    preset.baseUrl.ifBlank { "Eigene Base-URL" },
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selected) StatusBadge("Gewählt", MaterialTheme.colorScheme.primary)
                        }
                    }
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
                    enabled = selectedKind != ProviderKind.GENERIC_OPENAI || baseUrl.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Weiter") }
            }
            1 -> {
                SectionHeader("Ersten Account anlegen")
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
                PanelCard {
                    Text(
                        "Der Key wird nur verschlüsselt auf diesem Gerät gespeichert (Android Keystore) und nie in Logs oder Commits geschrieben.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                state.actionError?.let { error ->
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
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
                SectionHeader("Verbindung testen")
                if (provider != null && account != null) {
                    PanelCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            InitialAvatar(provider.displayName.take(1))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${provider.displayName} · ${account.label}", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Key: ${viewModel.maskedKey(account)}",
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            when {
                                state.testingAccounts.contains(account.id) ->
                                    StatusBadge("Testet", MaterialTheme.colorScheme.primary)
                                testResult?.success == true ->
                                    StatusBadge("Verbunden", MaterialTheme.colorScheme.primary)
                                testResult != null ->
                                    StatusBadge("Fehler", MaterialTheme.colorScheme.error)
                            }
                        }
                        when {
                            state.testingAccounts.contains(account.id) -> Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                Text("Teste …", style = MaterialTheme.typography.bodyMedium)
                            }
                            testResult?.success == true -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MonoChip("${testResult.modelCount} Modelle", highlighted = true)
                                MonoChip("${testResult.latencyMs} ms")
                            }
                            testResult != null -> Text(
                                "Fehlgeschlagen: ${testResult.error?.message ?: "unbekannt"}",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium
                            )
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
                    Text("Account wird gespeichert …", style = MaterialTheme.typography.bodyMedium)
                }
            }
            else -> {
                SectionHeader("Standardmodell wählen")
                if (state.loadingModelsFor != null) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
                state.modelsError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                val freeModels = ProviderRegistry.freeModels(models)
                val shown = if (freeModels.isNotEmpty()) freeModels else models
                shown.take(30).forEach { model ->
                    val assigned = state.config.aliases[ModelAlias.DEFAULT]?.modelId == model.id
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable {
                            provider?.let { viewModel.assignAlias(ModelAlias.DEFAULT, it.id, model.id) }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(
                            if (assigned) 2.dp else 1.dp,
                            if (assigned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                model.id,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f)
                            )
                            if (model.isFree) StatusBadge("Free", MaterialTheme.colorScheme.primary)
                            if (assigned) StatusBadge("Standard", MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                val assigned = state.config.aliases[ModelAlias.DEFAULT]
                if (assigned != null) {
                    PanelCard {
                        Text(
                            "Standardmodell gesetzt: ${assigned.modelId}",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "Fertig — du landest jetzt auf der Agenten-Übersicht. Dort öffnest du die Test-Session für deinen ersten echten Request.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(onClick = { step = 2 }, modifier = Modifier.fillMaxWidth()) {
                    Text("Zurück zum Test")
                }
            }
        }
    }
}
