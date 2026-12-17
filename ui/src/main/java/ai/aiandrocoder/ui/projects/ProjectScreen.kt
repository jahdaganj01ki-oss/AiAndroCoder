package ai.aiandrocoder.ui.projects

import ai.aiandrocoder.agent.AgentMode
import ai.aiandrocoder.agent.AutonomyLevel
import ai.aiandrocoder.agent.DiffKind
import ai.aiandrocoder.ui.components.MonoChip
import ai.aiandrocoder.ui.components.PanelCard
import ai.aiandrocoder.ui.components.SectionHeader
import ai.aiandrocoder.ui.components.StatusBadge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/** Project view: session chat with tool cards plus the file list with diff. */
@Composable
fun ProjectScreen(
    state: ProjectUiState,
    viewModel: ProjectViewModel,
    githubViewModel: ai.aiandrocoder.ui.github.GitHubViewModel
) {
    val githubState by githubViewModel.state.collectAsState()
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val project = state.selected ?: return
    var showFiles by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var questionAnswer by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(state.items.size) {
        if (state.items.isNotEmpty()) listState.animateScrollToItem(state.items.lastIndex)
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { viewModel.closeProject() }) { Text("‹ Zurück") }
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(project.name, style = MaterialTheme.typography.titleLarge)
                Text(
                    "${state.files.size} Dateien · Autonomie: ${autonomyLabel(project.autonomy)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace
                )
            }
            if (state.running) CircularProgressIndicator(modifier = Modifier.width(20.dp).height(20.dp))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !showFiles,
                onClick = { showFiles = false },
                label = { Text("Session") }
            )
            FilterChip(
                selected = showFiles,
                onClick = { showFiles = true },
                label = { Text("Dateien (${state.files.size})") }
            )
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = { viewModel.undo() }, enabled = state.canUndo && !state.running) {
                Text("Rückgängig")
            }
        }
        Spacer(Modifier.height(8.dp))

        if (showFiles) {
            FilesView(state, viewModel, modifier = Modifier.weight(1f))
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(AgentMode.PLAN, AgentMode.BUILD, AgentMode.ASK).forEach { mode ->
                            FilterChip(
                                selected = state.mode == mode,
                                onClick = { viewModel.setMode(mode) },
                                label = { Text(modeLabel(mode)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        modeHint(state.mode),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AutonomyLevel.entries.forEach { level ->
                            FilterChip(
                                selected = project.autonomy == level.name,
                                onClick = { viewModel.setAutonomy(level) },
                                label = { Text(autonomyLabel(level.name)) }
                            )
                        }
                    }
                    if (project.repoFullName != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MonoChip("GitHub")
                            Text(
                                "${project.repoFullName} · ${project.repoBranch ?: "main"}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    githubViewModel.pushProject(project) { updated ->
                                        viewModel.refreshSelected(updated)
                                    }
                                },
                                enabled = !githubState.pushing && !state.running
                            ) { Text(if (githubState.pushing) "Pusht …" else "Auf GitHub pushen") }
                            if (project.lastPushBranch != null) {
                                OutlinedButton(
                                    onClick = { githubViewModel.createPullRequest(project) },
                                    enabled = !githubState.pushing
                                ) { Text("PR erstellen") }
                            }
                        }
                        githubState.message?.let { message ->
                            Spacer(Modifier.height(4.dp))
                            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        githubState.error?.let { error ->
                            Spacer(Modifier.height(4.dp))
                            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        githubState.lastPrUrl?.let { url ->
                            Spacer(Modifier.height(4.dp))
                            TextButton(onClick = { uriHandler.openUri(url) }) { Text("PR auf GitHub öffnen") }
                        }
                        Text(
                            "Der Push geht auf einen neuen agent/…-Branch, ${project.repoBranch ?: "main"} bleibt unverändert.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MonoChip("Modell")
                        Text(
                            modelLabel(state, project.modelProviderId, project.modelId),
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = {
                            viewModel.loadModels()
                            showModelPicker = true
                        }) { Text("Wählen") }
                    }
                }
                items(state.items) { item -> SessionItemRow(item) }
                state.pendingApproval?.let { approval ->
                    item {
                        PanelCard {
                            StatusBadge("Freigabe nötig", MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(6.dp))
                            Text("${approval.toolName}: ${approval.path}", style = MaterialTheme.typography.titleSmall)
                            Text(approval.reason, style = MaterialTheme.typography.bodySmall)
                            Text(
                                approval.diffSummary,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { viewModel.resolveApproval(true) }, modifier = Modifier.weight(1f)) {
                                    Text("Freigeben")
                                }
                                OutlinedButton(onClick = { viewModel.resolveApproval(false) }, modifier = Modifier.weight(1f)) {
                                    Text("Ablehnen")
                                }
                            }
                        }
                    }
                }
                state.pendingQuestion?.let { question ->
                    item {
                        PanelCard {
                            StatusBadge("Rückfrage", MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(6.dp))
                            Text(question, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = questionAnswer,
                                onValueChange = { questionAnswer = it },
                                label = { Text("Deine Antwort") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    viewModel.answerQuestion(questionAnswer)
                                    questionAnswer = ""
                                },
                                enabled = questionAnswer.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Antworten") }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("Aufgabe an den Agenten") },
                    modifier = Modifier.weight(1f),
                    enabled = !state.running
                )
                if (state.running) {
                    OutlinedButton(onClick = { viewModel.stopRun() }) { Text("Stopp") }
                } else {
                    Button(
                        onClick = {
                            viewModel.send(input)
                            input = ""
                        },
                        enabled = input.isNotBlank()
                    ) { Text("Senden") }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showModelPicker) {
        ModelPickerDialog(state, viewModel, onDismiss = { showModelPicker = false })
    }
}

/** Grouped, filterable model choice for the project. */
@Composable
private fun ModelPickerDialog(state: ProjectUiState, viewModel: ProjectViewModel, onDismiss: () -> Unit) {
    val project = state.selected ?: return
    var query by remember { mutableStateOf("") }
    var freeOnly by remember { mutableStateOf(false) }
    var toolsOnly by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Modell wählen") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Suche (z. B. glm, llama, free)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = freeOnly,
                        onClick = { freeOnly = !freeOnly },
                        label = { Text("Nur Free") }
                    )
                    FilterChip(
                        selected = toolsOnly,
                        onClick = { toolsOnly = !toolsOnly },
                        label = { Text("Nur mit Tools") }
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (state.loadingModels) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.width(18.dp).height(18.dp))
                        Text("Modelle werden geladen …", style = MaterialTheme.typography.bodySmall)
                    }
                }
                state.modelsError?.let { error ->
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                }
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    item {
                        ModelRow(
                            title = "Alias: coder (Standard)",
                            detail = "Nutzt die Alias-Zuordnung aus dem Provider-Tab",
                            selected = project.modelId == null,
                            onClick = {
                                viewModel.setModel(null, null)
                                onDismiss()
                            }
                        )
                    }
                    val grouped = state.modelsByProvider.entries
                        .sortedBy { state.providerNames[it.key] ?: it.key }
                    for ((providerId, models) in grouped) {
                        val filtered = models.filter { model ->
                            (query.isBlank() || model.id.contains(query, ignoreCase = true)) &&
                                (!freeOnly || model.isFree) &&
                                (!toolsOnly || model.canUseTools)
                        }
                        if (filtered.isEmpty()) continue
                        item {
                            Spacer(Modifier.height(10.dp))
                            SectionHeader(state.providerNames[providerId] ?: providerId)
                        }
                        items(filtered) { model ->
                            ModelRow(
                                title = model.id,
                                detail = buildString {
                                    if (model.isFree) append("Free · ")
                                    append(
                                        when (model.supportsTools) {
                                            true -> "Tools: ja"
                                            false -> "Tools: nein"
                                            null -> "Tools: unbekannt"
                                        }
                                    )
                                    model.contextLength?.let { append(" · Kontext $it") }
                                },
                                selected = project.modelProviderId == providerId && project.modelId == model.id,
                                onClick = {
                                    viewModel.setModel(providerId, model.id)
                                    onDismiss()
                                }
                            )
                        }
                    }
                    if (!state.loadingModels && state.modelsByProvider.isEmpty()) {
                        item {
                            Text(
                                "Keine Modelle geladen. Prüfe im Provider-Tab, ob ein Account mit Key existiert.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Schließen") }
        }
    )
}

@Composable
private fun ModelRow(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth()
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                else MaterialTheme.colorScheme.surface
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                if (selected) StatusBadge("aktiv", MaterialTheme.colorScheme.primary)
            }
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun modelLabel(state: ProjectUiState, providerId: String?, modelId: String?): String =
    if (providerId == null || modelId == null) "Alias: coder"
    else "${state.providerNames[providerId] ?: providerId} · $modelId"

@Composable
private fun SessionItemRow(item: SessionItem) {
    when (item) {
        is SessionItem.UserItem -> PanelCard {
            MonoChip("Du")
            Spacer(Modifier.height(4.dp))
            Text(item.text, style = MaterialTheme.typography.bodyMedium)
        }
        is SessionItem.AssistantItem -> PanelCard {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MonoChip("Agent")
                item.servedBy?.let { MonoChip(it) }
            }
            Spacer(Modifier.height(4.dp))
            Text(item.text, style = MaterialTheme.typography.bodyMedium)
        }
        is SessionItem.ToolItem -> PanelCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MonoChip(item.name)
                when {
                    item.running -> StatusBadge("läuft", MaterialTheme.colorScheme.primary)
                    item.isError -> StatusBadge("Fehler", MaterialTheme.colorScheme.error)
                    else -> StatusBadge("fertig", MaterialTheme.colorScheme.primary)
                }
                item.diffSummary?.let { MonoChip(it) }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                item.detail,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = if (item.isError) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        is SessionItem.InfoItem -> Text(
            item.text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun FilesView(state: ProjectUiState, viewModel: ProjectViewModel, modifier: Modifier = Modifier) {
    val openPath = state.openFilePath
    if (openPath != null) {
        Column(modifier = modifier) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { viewModel.closeFile() }) { Text("‹ Dateien") }
                Spacer(Modifier.width(4.dp))
                Text(openPath, style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Monospace)
            }
            Text(
                "Diff gegen den letzten Snapshot (grün = neu, rot = entfernt).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(state.openFileDiff) { line ->
                    val (prefix, color) = when (line.kind) {
                        DiffKind.ADDED -> "+ " to MaterialTheme.colorScheme.primary
                        DiffKind.REMOVED -> "- " to MaterialTheme.colorScheme.error
                        DiffKind.CONTEXT -> "  " to MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        prefix + line.text,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = color,
                        modifier = Modifier.fillMaxWidth()
                            .background(
                                when (line.kind) {
                                    DiffKind.ADDED -> MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                                    DiffKind.REMOVED -> MaterialTheme.colorScheme.error.copy(alpha = 0.08f)
                                    DiffKind.CONTEXT -> MaterialTheme.colorScheme.background
                                }
                            )
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }
        }
    } else {
        LazyColumn(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item { SectionHeader("Projektdateien") }
            if (state.files.isEmpty()) {
                item {
                    Text(
                        "Noch keine Dateien.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(state.files) { path ->
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { viewModel.openFile(path) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(path, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

private fun modeLabel(mode: AgentMode): String = when (mode) {
    AgentMode.PLAN -> "Plan"
    AgentMode.BUILD -> "Build"
    AgentMode.ASK -> "Ask"
    AgentMode.FIX -> "Fix"
    AgentMode.REVIEW -> "Review"
}

private fun modeHint(mode: AgentMode): String = when (mode) {
    AgentMode.PLAN -> "Plan: Der Agent liest nur und erstellt einen Umsetzungsplan."
    AgentMode.BUILD -> "Build: Der Agent schreibt Dateien. Tipp: Modell mit Tool-Support wählen (Katalog im Provider-Tab)."
    AgentMode.ASK -> "Ask: Der Agent liest nur und beantwortet Fragen zum Projekt."
    else -> ""
}

private fun autonomyLabel(name: String): String = when (name) {
    AutonomyLevel.CAUTIOUS.name -> "Vorsichtig"
    AutonomyLevel.AUTONOMOUS.name -> "Autonom"
    else -> "Ausgewogen"
}
