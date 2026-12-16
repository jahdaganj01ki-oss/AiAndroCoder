package ai.aiandrocoder.ui.providers

import ai.aiandrocoder.core.config.RoutingStrategy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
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
        Text("Account-Wechsel", style = MaterialTheme.typography.headlineSmall)
        Text("Globale Strategie", style = MaterialTheme.typography.titleMedium)
        RoutingStrategy.entries.forEach { strategy ->
            FilterChip(
                selected = routing.globalStrategy == strategy,
                onClick = { viewModel.setGlobalStrategy(strategy) },
                label = { Text(strategyLabel(strategy)) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text(strategyDescription(routing.globalStrategy), style = MaterialTheme.typography.bodySmall)

        Text("Schutzregeln", style = MaterialTheme.typography.titleMedium)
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

        Text("Pro Provider überschreiben", style = MaterialTheme.typography.titleMedium)
        state.config.providers.forEach { provider ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(provider.displayName, style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = provider.strategyOverride == null,
                            onClick = { viewModel.setProviderStrategy(provider.id, null) },
                            label = { Text("Global") }
                        )
                    }
                    RoutingStrategy.entries.forEach { strategy ->
                        FilterChip(
                            selected = provider.strategyOverride == strategy,
                            onClick = { viewModel.setProviderStrategy(provider.id, strategy) },
                            label = { Text(strategyLabel(strategy)) }
                        )
                    }
                    val effective = provider.strategyOverride ?: routing.globalStrategy
                    if (effective == RoutingStrategy.MANUAL) {
                        Text("Manueller Account:", style = MaterialTheme.typography.bodySmall)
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
