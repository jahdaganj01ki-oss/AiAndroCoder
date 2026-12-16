package ai.aiandrocoder.ui.providers

import ai.aiandrocoder.core.config.RoutingStrategy
import ai.aiandrocoder.ui.components.InitialAvatar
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp

fun strategyLabel(strategy: RoutingStrategy): String = when (strategy) {
    RoutingStrategy.MANUAL -> "Manuell"
    RoutingStrategy.FAILOVER -> "Failover bei Fehlern"
    RoutingStrategy.ROUND_ROBIN -> "Round Robin"
    RoutingStrategy.WEIGHTED -> "Gewichtet"
    RoutingStrategy.BEST_ACCOUNT -> "Bester Account"
}

fun strategyDescription(strategy: RoutingStrategy): String = when (strategy) {
    RoutingStrategy.MANUAL -> "Immer der fest gewählte Account."
    RoutingStrategy.FAILOVER -> "Bei 401/403/429/5xx, Timeout oder leerer Antwort zum nächsten Account, danach zum nächsten Provider der Fallback-Kette."
    RoutingStrategy.ROUND_ROBIN -> "Reihum durch alle aktiven Accounts."
    RoutingStrategy.WEIGHTED -> "Verteilung nach der Gewichtung pro Account."
    RoutingStrategy.BEST_ACCOUNT -> "Niedrigste Fehlerquote, bei Gleichstand niedrigste Latenz (letzte 20 Anfragen)."
}

@Composable
fun RoutingSettingsScreen(state: ProvidersUiState, viewModel: ProvidersViewModel) {
    val routing = state.config.routing
    var cooldown by remember(routing.cooldownMinutes) { mutableStateOf(routing.cooldownMinutes.toString()) }
    var threshold by remember(routing.circuitBreakerThreshold) { mutableStateOf(routing.circuitBreakerThreshold.toString()) }
    var breakerMinutes by remember(routing.circuitBreakerMinutes) { mutableStateOf(routing.circuitBreakerMinutes.toString()) }
    var retries by remember(routing.retriesPerAccount) { mutableStateOf(routing.retriesPerAccount.toString()) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Account-Wechsel", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Wann die App zum nächsten Account wechselt — global oder pro Provider.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionHeader("Globale Strategie")
        RoutingStrategy.entries.forEach { strategy ->
            val selected = routing.globalStrategy == strategy
            Card(
                modifier = Modifier.fillMaxWidth().clickable { viewModel.setGlobalStrategy(strategy) },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    if (selected) 2.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                )
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(strategyLabel(strategy), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (selected) StatusBadge("Aktiv", MaterialTheme.colorScheme.primary)
                    }
                    Text(
                        strategyDescription(strategy),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        SectionHeader("Schutzregeln")
        PanelCard {
            NumberField("Cooldown nach 429 (Minuten)", cooldown) {
                cooldown = it
                it.toLongOrNull()?.let { value ->
                    viewModel.setRoutingSettings(routing.copy(cooldownMinutes = value))
                }
            }
            NumberField("Circuit Breaker nach Fehlern in Folge", threshold) {
                threshold = it
                it.toIntOrNull()?.let { value ->
                    viewModel.setRoutingSettings(routing.copy(circuitBreakerThreshold = value))
                }
            }
            NumberField("Circuit-Breaker-Pause (Minuten)", breakerMinutes) {
                breakerMinutes = it
                it.toLongOrNull()?.let { value ->
                    viewModel.setRoutingSettings(routing.copy(circuitBreakerMinutes = value))
                }
            }
            NumberField("Retries pro Account vor dem Wechsel", retries) {
                retries = it
                it.toIntOrNull()?.let { value ->
                    viewModel.setRoutingSettings(routing.copy(retriesPerAccount = value))
                }
            }
        }

        SectionHeader("Pro Provider überschreiben")
        state.config.providers.forEach { provider ->
            PanelCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    InitialAvatar(provider.displayName.take(1))
                    Text(provider.displayName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    StatusBadge(
                        strategyLabel(provider.strategyOverride ?: routing.globalStrategy),
                        MaterialTheme.colorScheme.primary
                    )
                }
                FilterChip(
                    selected = provider.strategyOverride == null,
                    onClick = { viewModel.setProviderStrategy(provider.id, null) },
                    label = { Text("Global übernehmen") }
                )
                RoutingStrategy.entries.forEach { strategy ->
                    FilterChip(
                        selected = provider.strategyOverride == strategy,
                        onClick = { viewModel.setProviderStrategy(provider.id, strategy) },
                        label = { Text(strategyLabel(strategy)) }
                    )
                }
                val effective = provider.strategyOverride ?: routing.globalStrategy
                if (effective == RoutingStrategy.MANUAL) {
                    Text(
                        "Manueller Account:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    provider.accounts.forEach { account ->
                        FilterChip(
                            selected = provider.manualAccountId == account.id,
                            onClick = { viewModel.setManualAccount(provider.id, account.id) },
                            label = { Text(account.label) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { c -> c.isDigit() }) },
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth()
    )
}
