package ai.aiandrocoder.ui.projects

import ai.aiandrocoder.agent.AgentEvent
import ai.aiandrocoder.agent.AgentLoop
import ai.aiandrocoder.agent.AgentMode
import ai.aiandrocoder.agent.ApprovalRequest
import ai.aiandrocoder.agent.AutonomyLevel
import ai.aiandrocoder.agent.DiffLine
import ai.aiandrocoder.agent.FileResult
import ai.aiandrocoder.agent.LineDiff
import ai.aiandrocoder.agent.ProjectFiles
import ai.aiandrocoder.agent.ProjectScaffold
import ai.aiandrocoder.agent.SnapshotManager
import ai.aiandrocoder.core.config.AppConfig
import ai.aiandrocoder.core.llm.ChatMessage
import ai.aiandrocoder.core.llm.ChatRole
import ai.aiandrocoder.core.llm.LlmResult
import ai.aiandrocoder.core.llm.ModelInfo
import ai.aiandrocoder.data.projects.ProjectRecord
import ai.aiandrocoder.ui.AppDependencies
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One rendered row in the project session. */
sealed class SessionItem {
    data class UserItem(val text: String) : SessionItem()
    data class AssistantItem(val text: String, val servedBy: String? = null) : SessionItem()
    data class ToolItem(
        val callId: String,
        val name: String,
        val detail: String,
        val running: Boolean = false,
        val isError: Boolean = false,
        val diffSummary: String? = null
    ) : SessionItem()
    data class InfoItem(val text: String) : SessionItem()
}

data class ProjectUiState(
    val projects: List<ProjectRecord> = emptyList(),
    val selected: ProjectRecord? = null,
    val items: List<SessionItem> = emptyList(),
    val mode: AgentMode = AgentMode.BUILD,
    val running: Boolean = false,
    val pendingApproval: ApprovalRequest? = null,
    val pendingQuestion: String? = null,
    val files: List<String> = emptyList(),
    val openFilePath: String? = null,
    val openFileDiff: List<DiffLine> = emptyList(),
    val canUndo: Boolean = false,
    val loaded: Boolean = false,
    /** Provider display names for grouping, keyed by provider id. */
    val providerNames: Map<String, String> = emptyMap(),
    val modelsByProvider: Map<String, List<ModelInfo>> = emptyMap(),
    val loadingModels: Boolean = false,
    val modelsError: String? = null
)

class ProjectViewModel(private val deps: AppDependencies) : ViewModel() {

    private val _state = MutableStateFlow(ProjectUiState())
    val state: StateFlow<ProjectUiState> = _state.asStateFlow()

    private var config: AppConfig = AppConfig()
    private var history: List<ChatMessage> = emptyList()
    private var runJob: Job? = null
    private var approvalDeferred: CompletableDeferred<Boolean>? = null
    private var questionDeferred: CompletableDeferred<String>? = null

    init {
        viewModelScope.launch {
            deps.configRepository.config.collect {
                config = it
                _state.update { state ->
                    state.copy(providerNames = it.providers.associate { p -> p.id to p.displayName })
                }
            }
        }
        viewModelScope.launch {
            _state.update { it.copy(projects = deps.projectStore.listProjects(), loaded = true) }
        }
    }

    fun createProject(name: String) {
        viewModelScope.launch {
            val record = deps.projectStore.createProject(name, "compose", AutonomyLevel.BALANCED.name)
            val files = ProjectFiles(deps.projectStore.projectDir(record.id))
            ProjectScaffold.writeInto(files, record.name)
            _state.update { it.copy(projects = deps.projectStore.listProjects()) }
            selectProject(record.id)
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            deps.projectStore.deleteProject(projectId)
            _state.update {
                it.copy(
                    projects = deps.projectStore.listProjects(),
                    selected = if (it.selected?.id == projectId) null else it.selected
                )
            }
        }
    }

    fun selectProject(projectId: String) {
        viewModelScope.launch {
            val record = deps.projectStore.listProjects().firstOrNull { it.id == projectId } ?: return@launch
            history = deps.projectStore.loadSession(projectId)
            _state.update {
                it.copy(
                    selected = record,
                    items = itemsFromHistory(history),
                    openFilePath = null,
                    openFileDiff = emptyList()
                )
            }
            refreshFiles()
        }
    }

    fun closeProject() {
        _state.update { it.copy(selected = null, items = emptyList(), openFilePath = null) }
    }

    /** Reloads the project list (e.g. after a GitHub import). */
    fun reloadProjects() {
        viewModelScope.launch {
            _state.update { it.copy(projects = deps.projectStore.listProjects()) }
        }
    }

    /** Adopts an externally updated record (e.g. after a push). */
    fun refreshSelected(record: ProjectRecord) {
        _state.update { it.copy(selected = record) }
        reloadProjects()
    }

    fun setMode(mode: AgentMode) {
        _state.update { it.copy(mode = mode) }
    }

    /** Loads the model catalog of every provider with an enabled account. */
    fun loadModels() {
        if (_state.value.loadingModels) return
        viewModelScope.launch {
            _state.update { it.copy(loadingModels = true, modelsError = null) }
            val byProvider = mutableMapOf<String, List<ModelInfo>>()
            var firstError: String? = null
            for (provider in config.providers) {
                val account = provider.enabledAccounts().firstOrNull() ?: continue
                when (val result = deps.llmClient.listModels(provider, account)) {
                    is LlmResult.Success -> byProvider[provider.id] = result.value
                    is LlmResult.Failure -> if (firstError == null) {
                        firstError = "${provider.displayName}: ${result.error.message}"
                    }
                }
            }
            _state.update {
                it.copy(
                    modelsByProvider = byProvider,
                    loadingModels = false,
                    modelsError = firstError
                )
            }
        }
    }

    /** Sets the project's direct model; null/null returns to the coder alias. */
    fun setModel(providerId: String?, modelId: String?) {
        val record = _state.value.selected ?: return
        viewModelScope.launch {
            val updated = record.copy(modelProviderId = providerId, modelId = modelId)
            deps.projectStore.updateProject(updated)
            _state.update { it.copy(selected = updated) }
        }
    }

    fun setAutonomy(level: AutonomyLevel) {
        val record = _state.value.selected ?: return
        viewModelScope.launch {
            val updated = record.copy(autonomy = level.name)
            deps.projectStore.updateProject(updated)
            _state.update { it.copy(selected = updated) }
        }
    }

    fun send(text: String) {
        val record = _state.value.selected ?: return
        if (_state.value.running || text.isBlank()) return
        val files = ProjectFiles(deps.projectStore.projectDir(record.id))
        val loop = AgentLoop(deps.routingClient, { config })
        _state.update {
            it.copy(items = it.items + SessionItem.UserItem(text), running = true)
        }
        val modelProviderId = record.modelProviderId
        val modelId = record.modelId
        runJob = viewModelScope.launch {
            val result = loop.run(
                files = files,
                projectName = record.name,
                history = history,
                userText = text,
                mode = _state.value.mode,
                autonomy = autonomyOf(record),
                approve = { request ->
                    val deferred = CompletableDeferred<Boolean>()
                    approvalDeferred = deferred
                    _state.update { it.copy(pendingApproval = request) }
                    val decision = deferred.await()
                    _state.update { it.copy(pendingApproval = null) }
                    decision
                },
                askUser = { question ->
                    val deferred = CompletableDeferred<String>()
                    questionDeferred = deferred
                    _state.update { it.copy(pendingQuestion = question) }
                    val answer = deferred.await()
                    _state.update { it.copy(pendingQuestion = null) }
                    answer
                },
                onEvent = { event -> onAgentEvent(event) },
                modelOverride = if (modelProviderId != null && modelId != null) {
                    modelProviderId to modelId
                } else null
            )
            history = result.messages
            deps.projectStore.saveSession(record.id, history)
            deps.projectStore.updateProject(record)
            _state.update { it.copy(running = false, projects = deps.projectStore.listProjects()) }
            refreshFiles()
        }
    }

    fun stopRun() {
        runJob?.cancel()
        approvalDeferred?.complete(false)
        questionDeferred?.complete("")
        _state.update {
            it.copy(
                running = false,
                pendingApproval = null,
                pendingQuestion = null,
                items = it.items + SessionItem.InfoItem("Lauf abgebrochen.")
            )
        }
    }

    fun resolveApproval(accepted: Boolean) {
        approvalDeferred?.complete(accepted)
    }

    fun answerQuestion(answer: String) {
        questionDeferred?.complete(answer)
    }

    fun undo() {
        val record = _state.value.selected ?: return
        viewModelScope.launch {
            val files = ProjectFiles(deps.projectStore.projectDir(record.id))
            val restored = SnapshotManager(files).restoreLatest()
            _state.update {
                it.copy(
                    items = it.items + SessionItem.InfoItem(
                        if (restored) "Letzter Lauf rückgängig gemacht." else "Kein Snapshot vorhanden."
                    ),
                    openFilePath = null,
                    openFileDiff = emptyList()
                )
            }
            refreshFiles()
        }
    }

    fun openFile(path: String) {
        val record = _state.value.selected ?: return
        viewModelScope.launch {
            val files = ProjectFiles(deps.projectStore.projectDir(record.id))
            val current = (files.read(path) as? FileResult.Ok)?.value ?: ""
            val snapshotText = snapshotContent(files, path)
            _state.update {
                it.copy(
                    openFilePath = path,
                    openFileDiff = LineDiff.diff(snapshotText ?: current, current)
                )
            }
        }
    }

    fun closeFile() {
        _state.update { it.copy(openFilePath = null, openFileDiff = emptyList()) }
    }

    private fun refreshFiles() {
        val record = _state.value.selected ?: return
        viewModelScope.launch {
            val files = ProjectFiles(deps.projectStore.projectDir(record.id))
            _state.update {
                it.copy(
                    files = files.listFiles(),
                    canUndo = SnapshotManager(files).latestSnapshot() != null
                )
            }
        }
    }

    private fun snapshotContent(files: ProjectFiles, path: String): String? {
        val manifest = SnapshotManager(files).latestSnapshot() ?: return null
        val file = File(File(files.root, ProjectFiles.SNAPSHOT_DIR), "${manifest.id}/$path")
        return if (file.exists()) file.readText() else ""
    }

    private fun onAgentEvent(event: AgentEvent) {
        _state.update { state ->
            when (event) {
                is AgentEvent.AssistantText -> state.copy(
                    items = state.items + SessionItem.AssistantItem(event.text, event.servedBy)
                )
                is AgentEvent.ToolStarted -> state.copy(
                    items = state.items + SessionItem.ToolItem(
                        callId = event.call.id,
                        name = event.call.name,
                        detail = event.call.argumentsJson.take(120),
                        running = true
                    )
                )
                is AgentEvent.ToolFinished -> state.copy(
                    items = state.items.map { item ->
                        if (item is SessionItem.ToolItem && item.callId == event.call.id) {
                            item.copy(
                                running = false,
                                detail = event.outcome.resultText.take(240),
                                isError = event.outcome.isError,
                                diffSummary = event.outcome.diffSummary
                            )
                        } else item
                    }
                )
                is AgentEvent.Finished -> state.copy(
                    items = state.items + SessionItem.InfoItem(event.reason)
                )
                is AgentEvent.Failed -> state.copy(
                    items = state.items + SessionItem.InfoItem("Fehler: ${event.message}")
                )
            }
        }
    }

    private fun autonomyOf(record: ProjectRecord): AutonomyLevel =
        runCatching { AutonomyLevel.valueOf(record.autonomy) }.getOrDefault(AutonomyLevel.BALANCED)

    private fun itemsFromHistory(messages: List<ChatMessage>): List<SessionItem> {
        val items = mutableListOf<SessionItem>()
        val toolResults = messages.filter { it.role == ChatRole.TOOL }
            .associateBy { it.toolCallId }
        for (message in messages) {
            when (message.role) {
                ChatRole.USER -> items += SessionItem.UserItem(message.content)
                ChatRole.ASSISTANT -> {
                    if (message.content.isNotBlank()) items += SessionItem.AssistantItem(message.content)
                    for (call in message.toolCalls) {
                        val result = toolResults[call.id]
                        items += SessionItem.ToolItem(
                            callId = call.id,
                            name = call.name,
                            detail = result?.content?.take(240) ?: call.argumentsJson.take(120)
                        )
                    }
                }
                else -> Unit
            }
        }
        return items
    }
}
