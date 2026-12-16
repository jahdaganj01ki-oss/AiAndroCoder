package ai.aiandrocoder.ui.providers

import ai.aiandrocoder.ui.components.InitialAvatar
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/**
 * Agent home: live status at the top, session list below. Project sessions
 * arrive with milestone M3; the test session exercises the routing layer.
 */
@Composable
fun AgentenHomeScreen(
    state: ProvidersUiState,
    onOpenChat: () -> Unit,
    onOpenProviders: () -> Unit
) {
    val now = remember { System.currentTimeMillis() }
    val totalAccounts = state.config.providers.sumOf { it.accounts.size }
    val readyAccounts = state.config.providers.sumOf { provider ->
        provider.enabledAccounts().count { account ->
            state.accountStates[account.id]?.isAvailable(now) ?: true
        }
    }
    val totalRequests = state.accountStates.values.sumOf { it.requestCount }
    val totalErrors = state.accountStates.values.sumOf { it.errorCount }
    val defaultTarget = state.config.aliases[ai.aiandrocoder.core.config.ModelAlias.DEFAULT]

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("AiAndroCoder", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Agenten-Steuerung · Free-Modelle, mehrere Accounts, automatischer Wechsel",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (state.chatBusy) {
            PanelCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatusBadge("Active now", MaterialTheme.colorScheme.primary)
                    Text("Eine Anfrage läuft …", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MonoChip("$readyAccounts/$totalAccounts Accounts bereit", highlighted = readyAccounts > 0)
            MonoChip("$totalRequests Anfragen")
            MonoChip("$totalErrors Fehler")
        }

        SectionHeader("Sessions")
        PanelCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InitialAvatar("T")
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Test-Session", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (defaultTarget == null) "Kein Standardmodell zugewiesen"
                        else "default → ${defaultTarget.modelId}",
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
            Text(
                "Prüft einen echten Request über Router, Failover und Fallback-Kette.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onOpenChat, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text("  Session öffnen")
            }
        }

        PanelCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InitialAvatar("P")
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Projekt-Sessions", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Komplette Apps per Agent bauen — kommt mit Meilenstein 3.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusBadge("M3", MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        SectionHeader("Provider")
        state.config.providers.forEach { provider ->
            PanelCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    InitialAvatar(provider.displayName.take(1))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(provider.displayName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${provider.accounts.size} Accounts · ${provider.baseUrl}",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusBadge(
                        if (provider.accounts.isEmpty()) "Leer" else "Aktiv",
                        if (provider.accounts.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        Button(onClick = onOpenProviders, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Text("  Provider verwalten")
        }
    }
}
