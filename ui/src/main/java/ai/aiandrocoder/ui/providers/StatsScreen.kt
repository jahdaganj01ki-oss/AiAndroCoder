package ai.aiandrocoder.ui.providers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StatsScreen(state: ProvidersUiState) {
    val now = remember { System.currentTimeMillis() }
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.GERMANY) }
    val dateFormat = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Statistiken", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Zähler pro Account aus dem Routing (persistiert) und das Request-Protokoll seit App-Start.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        state.config.providers.forEach { provider ->
            item {
                Text(provider.displayName, style = MaterialTheme.typography.titleMedium)
            }
            items(provider.accounts, key = { it.id }) { account ->
                val accountState = state.accountStates[account.id]
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(account.label, style = MaterialTheme.typography.bodyLarge)
                        if (accountState == null || accountState.requestCount == 0L) {
                            Text("Noch keine Anfragen.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            Text(
                                "Anfragen ${accountState.requestCount} · Fehler ${accountState.errorCount} · Rate-Limits ${accountState.rateLimitCount}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Fehlerquote (letzte 20): ${(accountState.recentErrorRate * 100).toInt()} % · " +
                                    "Ø Latenz: ${if (accountState.recentAverageLatencyMs == Double.MAX_VALUE) "–" else "${accountState.recentAverageLatencyMs.toInt()} ms"}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (accountState.lastUsedMs > 0) {
                                Text(
                                    "Letzte Nutzung: ${dateFormat.format(Date(accountState.lastUsedMs))}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            val status = when {
                                accountState.isCircuitOpen(now) ->
                                    "Circuit Breaker offen bis ${timeFormat.format(Date(accountState.circuitOpenUntilMs))}"
                                accountState.isCoolingDown(now) ->
                                    "Cooldown bis ${timeFormat.format(Date(accountState.cooldownUntilMs))}"
                                !account.enabled -> "Deaktiviert"
                                else -> "Bereit"
                            }
                            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        item {
            Text("Request-Protokoll", style = MaterialTheme.typography.titleMedium)
            if (state.requestLog.isEmpty()) {
                Text("Noch keine Anfragen in dieser Sitzung.", style = MaterialTheme.typography.bodySmall)
            }
        }
        items(state.requestLog.reversed()) { entry ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "${timeFormat.format(Date(entry.timestampMs))} · ${entry.accountLabel} · ${entry.modelId}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        if (entry.success) "OK · ${entry.latencyMs} ms" else "Fehler · ${entry.latencyMs} ms · ${entry.errorMessage ?: ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (entry.success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                    entry.switchReason?.let {
                        Text("Wechselgrund: $it", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
