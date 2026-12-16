package ai.aiandrocoder.ui.providers

import ai.aiandrocoder.ui.components.MonoChip
import ai.aiandrocoder.ui.components.PanelCard
import ai.aiandrocoder.ui.components.SectionHeader
import ai.aiandrocoder.ui.components.StatusBadge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StatsScreen(state: ProvidersUiState) {
    val now = remember { System.currentTimeMillis() }
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.GERMANY) }
    val dateFormat = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY) }
    val totalRequests = state.accountStates.values.sumOf { it.requestCount }
    val totalErrors = state.accountStates.values.sumOf { it.errorCount }
    val totalRateLimits = state.accountStates.values.sumOf { it.rateLimitCount }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Statistiken", style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MonoChip("$totalRequests Anfragen", highlighted = true)
                    MonoChip("$totalErrors Fehler")
                    MonoChip("$totalRateLimits Rate-Limits")
                }
                Text(
                    "Zähler pro Account (persistiert) und das Request-Protokoll seit App-Start.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        state.config.providers.forEach { provider ->
            item {
                SectionHeader(provider.displayName)
            }
            items(provider.accounts, key = { it.id }) { account ->
                val accountState = state.accountStates[account.id]
                PanelCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(account.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        val (statusText, statusColor) = when {
                            accountState?.isCircuitOpen(now) == true ->
                                "Circuit offen" to MaterialTheme.colorScheme.error
                            accountState?.isCoolingDown(now) == true ->
                                "Cooldown" to MaterialTheme.colorScheme.error
                            !account.enabled ->
                                "Deaktiviert" to MaterialTheme.colorScheme.onSurfaceVariant
                            else -> "Bereit" to MaterialTheme.colorScheme.primary
                        }
                        StatusBadge(statusText, statusColor)
                    }
                    if (accountState == null || accountState.requestCount == 0L) {
                        Text(
                            "Noch keine Anfragen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MonoChip("${accountState.requestCount} Anfragen")
                            MonoChip("${accountState.errorCount} Fehler")
                            MonoChip("${accountState.rateLimitCount} Rate-Limits")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MonoChip("Fehlerquote ${(accountState.recentErrorRate * 100).toInt()} %")
                            MonoChip(
                                "Ø Latenz " + if (accountState.recentAverageLatencyMs == Double.MAX_VALUE) "–"
                                else "${accountState.recentAverageLatencyMs.toInt()} ms"
                            )
                        }
                        if (accountState.lastUsedMs > 0) {
                            Text(
                                "Letzte Nutzung: ${dateFormat.format(Date(accountState.lastUsedMs))}",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        when {
                            accountState.isCircuitOpen(now) -> Text(
                                "Circuit Breaker offen bis ${timeFormat.format(Date(accountState.circuitOpenUntilMs))}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            accountState.isCoolingDown(now) -> Text(
                                "Cooldown bis ${timeFormat.format(Date(accountState.cooldownUntilMs))}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionHeader("Request-Protokoll")
                if (state.requestLog.isEmpty()) {
                    Text(
                        "Noch keine Anfragen in dieser Sitzung.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        items(state.requestLog.reversed()) { entry ->
            PanelCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        timeFormat.format(Date(entry.timestampMs)),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StatusBadge(
                        if (entry.success) "OK · ${entry.latencyMs} ms" else "Fehler · ${entry.latencyMs} ms",
                        if (entry.success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    "${entry.accountLabel} · ${entry.modelId}",
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelMedium
                )
                if (!entry.success) {
                    Text(
                        entry.errorMessage ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                entry.switchReason?.let {
                    MonoChip("Wechsel: $it", highlighted = true)
                }
            }
        }
    }
}
