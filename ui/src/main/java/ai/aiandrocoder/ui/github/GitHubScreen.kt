package ai.aiandrocoder.ui.github

import ai.aiandrocoder.data.projects.ProjectRecord
import ai.aiandrocoder.ui.components.MonoChip
import ai.aiandrocoder.ui.components.PanelCard
import ai.aiandrocoder.ui.components.SectionHeader
import ai.aiandrocoder.ui.components.StatusBadge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/**
 * GitHub connection and repository choice: connect via PAT or device flow,
 * then open an existing repo as a local project or create a new one.
 */
@Composable
fun GitHubScreen(
    viewModel: GitHubViewModel,
    onBack: () -> Unit,
    onImported: (ProjectRecord) -> Unit
) {
    val state by viewModel.state.collectAsState()
    val uriHandler = LocalUriHandler.current
    var pat by remember { mutableStateOf("") }
    var clientId by remember(state.clientId) { mutableStateOf(state.clientId) }
    var query by remember { mutableStateOf("") }
    var showCreate by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.refreshConnection() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = onBack) { Text("‹ Zurück") }
                Column {
                    Text("GitHub", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        state.connectedLogin?.let { "Verbunden als $it" } ?: "Nicht verbunden",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        state.error?.let { error ->
            item { Text(error, color = MaterialTheme.colorScheme.error) }
        }
        state.message?.let { message ->
            item { Text(message, color = MaterialTheme.colorScheme.primary) }
        }

        if (state.connectedLogin == null) {
            item {
                PanelCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader("Mit Personal Access Token verbinden")
                        Text(
                            "Erstelle auf GitHub ein Token mit den Rechten repo und workflow (Settings → Developer settings → Personal access tokens) und füge es hier ein. Es wird nur verschlüsselt auf dem Handy gespeichert.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = pat,
                            onValueChange = { pat = it },
                            label = { Text("GitHub-Token (PAT)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { viewModel.connectWithPat(pat) },
                            enabled = !state.busy && pat.isNotBlank()
                        ) { Text("Verbinden") }
                    }
                }
            }
            item {
                PanelCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader("Mit OAuth Device Flow verbinden")
                        Text(
                            "Braucht die Client-ID einer eigenen GitHub-OAuth-App (Settings → Developer settings → OAuth Apps, Device Flow aktivieren). Danach gibst du nur noch einen Code im Browser ein.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = clientId,
                            onValueChange = { clientId = it },
                            label = { Text("OAuth-Client-ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { viewModel.startDeviceFlow(clientId) },
                            enabled = !state.busy && clientId.isNotBlank()
                        ) { Text("Device Flow starten") }
                        state.deviceUserCode?.let { code ->
                            Text(
                                code,
                                style = MaterialTheme.typography.headlineMedium,
                                fontFamily = FontFamily.Monospace
                            )
                            OutlinedButton(onClick = {
                                state.deviceVerificationUrl?.let { uriHandler.openUri(it) }
                            }) { Text("Im Browser öffnen und Code eingeben") }
                            Text(
                                "Die App wartet auf deine Bestätigung …",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MonoChip(state.connectedLogin ?: "")
                    OutlinedButton(onClick = { viewModel.loadRepos() }) { Text("Repos aktualisieren") }
                    OutlinedButton(onClick = { viewModel.disconnect() }) { Text("Trennen") }
                }
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Repo suchen") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                Button(onClick = { showCreate = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Neues Repo anlegen")
                }
            }
            if (state.loadingRepos) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator()
                        Text("Repos werden geladen …")
                    }
                }
            }
            val filtered = state.repos.filter {
                query.isBlank() || it.fullName.contains(query, ignoreCase = true)
            }
            items(filtered) { repo ->
                PanelCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(repo.fullName, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
                            if (repo.isPrivate) StatusBadge("privat", MaterialTheme.colorScheme.primary)
                        }
                        Text(
                            "Branch: ${repo.defaultBranch}" + (repo.description?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { viewModel.importRepo(repo, onImported) },
                            enabled = state.importingRepo == null
                        ) {
                            Text(
                                if (state.importingRepo == repo.fullName) "Wird importiert …"
                                else "Als Projekt öffnen"
                            )
                        }
                    }
                }
            }
            if (!state.loadingRepos && filtered.isEmpty()) {
                item {
                    Text(
                        "Keine Repos gefunden.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showCreate) {
        CreateRepoDialog(
            onDismiss = { showCreate = false },
            onCreate = { name, isPrivate ->
                showCreate = false
                viewModel.createRepo(name, isPrivate) { repo ->
                    viewModel.importRepo(repo, onImported)
                }
            }
        )
    }
}

@Composable
private fun CreateRepoDialog(onDismiss: () -> Unit, onCreate: (String, Boolean) -> Unit) {
    var name by remember { mutableStateOf("") }
    var isPrivate by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Neues GitHub-Repo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Repo-Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                    Text(if (isPrivate) "Privat" else "Öffentlich")
                }
                Text(
                    "Das Repo wird mit einer README angelegt und gleich als Projekt importiert.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = { onCreate(name, isPrivate) }, enabled = name.isNotBlank()) { Text("Anlegen") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}
