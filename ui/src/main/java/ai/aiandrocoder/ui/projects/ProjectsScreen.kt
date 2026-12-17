package ai.aiandrocoder.ui.projects

import ai.aiandrocoder.ui.components.InitialAvatar
import ai.aiandrocoder.ui.components.MonoChip
import ai.aiandrocoder.ui.components.PanelCard
import ai.aiandrocoder.ui.components.SectionHeader
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Agents home: local projects plus the provider test session. */
@Composable
fun ProjectsScreen(
    state: ProjectUiState,
    viewModel: ProjectViewModel,
    onOpenTestChat: () -> Unit,
    onOpenProviders: () -> Unit,
    onOpenGitHub: () -> Unit
) {
    var showNewProject by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    val dateFormat = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(16.dp))
            Text("Agenten", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Starte ein neues lokales Projekt oder arbeite an einem vorhandenen GitHub-Repo weiter. Der Agent schreibt nur in das jeweilige Projekt.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { showNewProject = true }, modifier = Modifier.weight(1f)) {
                    Text("Neues Projekt")
                }
                OutlinedButton(onClick = onOpenGitHub, modifier = Modifier.weight(1f)) {
                    Text("GitHub-Repo öffnen")
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenTestChat, modifier = Modifier.fillMaxWidth()) {
                Text("Test-Session")
            }
            Spacer(Modifier.height(16.dp))
            SectionHeader("Projekte")
        }
        if (state.projects.isEmpty()) {
            item {
                PanelCard {
                    Text(
                        "Noch keine Projekte. Lege eins an und sage dem Agenten im Build-Modus, was er bauen soll.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onOpenProviders) { Text("Provider einrichten") }
                }
            }
        }
        items(state.projects) { project ->
            PanelCard(
                modifier = Modifier.fillMaxWidth().clickable { viewModel.selectProject(project.id) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InitialAvatar(project.name)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(project.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Geändert: ${dateFormat.format(Date(project.updatedAt))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    MonoChip("Compose")
                    project.repoFullName?.let { MonoChip(it) }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { viewModel.deleteProject(project.id) }) {
                        Text("Löschen", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showNewProject) {
        AlertDialog(
            onDismissRequest = { showNewProject = false },
            title = { Text("Neues Projekt") },
            text = {
                Column {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Projektname") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Startet mit einem kleinen Compose-Gerüst (Gradle, Manifest, MainActivity).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createProject(newName)
                        newName = ""
                        showNewProject = false
                    },
                    enabled = newName.isNotBlank()
                ) { Text("Anlegen") }
            },
            dismissButton = {
                TextButton(onClick = { showNewProject = false }) { Text("Abbrechen") }
            }
        )
    }
}
