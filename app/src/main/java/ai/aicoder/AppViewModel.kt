package ai.aicoder

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ai.aicoder.agent.AgentLoop
import ai.aicoder.agent.AgentResult
import ai.aicoder.agent.BuildRunner
import ai.aicoder.agent.BuildStrategy
import ai.aicoder.agent.FailureAction
import ai.aicoder.agent.PlanMappers
import ai.aicoder.agent.PlanRecord
import ai.aicoder.agent.PlanStep
import ai.aicoder.core.AgentMode
import ai.aicoder.core.AppConfig
import ai.aicoder.core.RouteTarget
import ai.aicoder.core.StepStatus
import ai.aicoder.core.ToolName
import ai.aicoder.data.MessageEntity
import ai.aicoder.data.PlanStepEntity
import ai.aicoder.data.SessionEntity
import ai.aicoder.providers.ToolCall
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

/** UI-facing state for the whole app. */
data class ChatUiState(
    val running: Boolean = false,
    val streamingText: String = "",
    val error: String? = null,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as AiCoderApp).container
    private val configStore = container.configStore
    private val keyStore = container.keyStore
    private val statsStore = container.statsStore
    private val projectStore = container.projectStore
    private val router = container.router
    private val loop = container.agentLoop
    private val sessionDao = container.sessionDao
    private val messageDao = container.messageDao
    private val planStepDao = container.planStepDao

    private var runJob: Job? = null

    val config: StateFlow<AppConfig> = configStore.configFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppConfig())

    val sessions: StateFlow<List<SessionEntity>> = sessionDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _currentSession = MutableStateFlow<SessionEntity?>(null)
    val currentSession = _currentSession.asStateFlow()

    private val _messages = MutableStateFlow<List<MessageEntity>>(emptyList())
    val messages = _messages.asStateFlow()

    private val _planSteps = MutableStateFlow<List<PlanStepEntity>>(emptyList())
    val planSteps = _planSteps.asStateFlow()

    private val _chat = MutableStateFlow(ChatUiState())
    val chat = _chat.asStateFlow()

    private val _projectUri = MutableStateFlow(projectStore.currentUriString())
    val projectUri = _projectUri.asStateFlow()

    init {
        viewModelScope.launch {
            container.refreshConfig()
            config.collect { container.refreshConfig() }
        }
    }

    // ---- Config / providers / accounts ----

    fun saveConfig(transform: (AppConfig) -> AppConfig) {
        viewModelScope.launch {
            configStore.update(transform)
            container.refreshConfig()
        }
    }

    fun setAccountKey(providerId: String, accountId: String, key: String) {
        keyStore.putKey(accountId, key)
    }

    fun hasKey(accountId: String): Boolean = keyStore.hasKey(accountId)

    fun deleteProvider(providerId: String) = saveConfig { cfg ->
        cfg.copy(providers = cfg.providers.filterNot { it.id == providerId })
    }

    fun addAccount(providerId: String, accountId: String, label: String, weight: Int, costLimit: Double) =
        saveConfig { cfg ->
            cfg.copy(providers = cfg.providers.map { p ->
                if (p.id == providerId) p.copy(accounts = p.accounts + ai.aicoder.core.AccountConfig(accountId, label, weight, costLimit)) else p
            })
        }

    fun deleteAccount(providerId: String, accountId: String) = saveConfig { cfg ->
        cfg.copy(providers = cfg.providers.map { p ->
            if (p.id == providerId) p.copy(accounts = p.accounts.filterNot { it.id == accountId }) else p
        })
    }

    fun setAlias(name: String, providerId: String, model: String) = saveConfig { cfg ->
        cfg.copy(aliases = cfg.aliases + (name to ai.aicoder.core.ModelAlias(providerId, model)))
    }

    fun removeAlias(name: String) = saveConfig { cfg ->
        cfg.copy(aliases = cfg.aliases - name)
    }

    fun setDefaultMode(mode: AgentMode) = saveConfig { cfg -> cfg.copy(defaultMode = mode) }

    // ---- Project folder ----

    fun setProjectFolder(uri: Uri) {
        projectStore.setFolder(uri)
        _projectUri.value = uri.toString()
    }

    fun clearProjectFolder() {
        projectStore.clearFolder()
        _projectUri.value = null
    }

    // ---- Sessions ----

    fun createSession(mode: AgentMode, model: String? = null): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val session = SessionEntity(
            id = id,
            projectId = projectStore.currentUriString() ?: "default",
            title = "Neue Sitzung",
            mode = mode.name,
            model = model,
            createdAt = now,
            updatedAt = now,
        )
        viewModelScope.launch { sessionDao.upsert(session) }
        _currentSession.value = session
        _messages.value = emptyList()
        _planSteps.value = emptyList()
        return id
    }

    fun selectSession(session: SessionEntity) {
        _currentSession.value = session
        viewModelScope.launch {
            _messages.value = messageDao.getForSession(session.id)
            _planSteps.value = planStepDao.getForSession(session.id)
        }
    }

    fun setSessionMode(mode: AgentMode) {
        val session = _currentSession.value ?: return
        viewModelScope.launch {
            val updated = session.copy(mode = mode.name, updatedAt = System.currentTimeMillis())
            sessionDao.update(updated)
            _currentSession.value = updated
        }
    }

    fun deleteSession(id: String) = viewModelScope.launch {
        sessionDao.delete(id)
        if (_currentSession.value?.id == id) {
            _currentSession.value = null
            _messages.value = emptyList()
            _planSteps.value = emptyList()
        }
    }

    fun clearSessions() = viewModelScope.launch {
        sessionDao.clear()
        _currentSession.value = null
        _messages.value = emptyList()
        _planSteps.value = emptyList()
    }

    fun clearPlan() = viewModelScope.launch {
        val session = _currentSession.value ?: return@launch
        planStepDao.clearForSession(session.id)
        _planSteps.value = emptyList()
    }

    // ---- Chat / agent run ----

    fun sendPrompt(prompt: String) {
        if (prompt.isBlank()) return
        if (_currentSession.value == null) createSession(config.value.defaultMode)
        val session = _currentSession.value!!
        val mode = runCatching { AgentMode.valueOf(session.mode) }.getOrDefault(AgentMode.PLAN)
        val model = session.model ?: "default"
        _chat.value = ChatUiState(running = true)
        runJob = viewModelScope.launch {
            try {
                val targets = router.resolveTargets(model)
                val systemPrompt = AgentLoop.buildSystemPrompt(projectStore, mode)
                persistMessage(session.id, "user", prompt)
                val listener = streamingListener(session.id)
                val request = ai.aicoder.agent.LoopRequest(
                    sessionId = session.id,
                    prompt = prompt,
                    mode = mode,
                    model = model,
                    targets = targets,
                    agentConfig = config.value.agent,
                    systemPrompt = systemPrompt,
                )
                val result = loop.run(request, listener)
                persistMessage(session.id, "assistant", result.text.ifBlank { _chat.value.streamingText })
                if (result.plan != null) persistPlan(session.id, result.plan!!)
                touchSession(session.copy(updatedAt = System.currentTimeMillis()))
                _chat.value = ChatUiState(running = false, error = if (result.timedOut) "Timeout" else null)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                _chat.value = ChatUiState(running = false, error = t.message)
            }
        }
    }

    fun cancel() {
        runJob?.cancel()
        _chat.value = _chat.value.copy(running = false)
    }

    private fun streamingListener(sessionId: String) = object : ai.aicoder.agent.AgentLoopListener {
        override fun onDelta(text: String) {
            _chat.value = _chat.value.copy(streamingText = _chat.value.streamingText + text)
        }

        override fun onPlan(plan: PlanRecord) {
            viewModelScope.launch { persistPlan(sessionId, plan) }
        }
    }

    private suspend fun persistMessage(sessionId: String, role: String, content: String) {
        val index = messageDao.nextIndex(sessionId) + 1
        messageDao.insert(
            MessageEntity(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                role = role,
                content = content,
                createdAt = System.currentTimeMillis(),
                orderIndex = index,
            ),
        )
        _messages.value = messageDao.getForSession(sessionId)
    }

    private suspend fun persistPlan(sessionId: String, plan: PlanRecord) {
        planStepDao.clearForSession(sessionId)
        plan.steps.forEach { planStepDao.upsert(PlanMappers.toEntity(it, sessionId)) }
        _planSteps.value = planStepDao.getForSession(sessionId)
    }

    private suspend fun touchSession(session: SessionEntity) {
        sessionDao.update(session)
        _currentSession.value = session
    }

    // ---- Plan execution ----

    fun executePlan(strategy: BuildStrategy) {
        val session = _currentSession.value ?: return
        val mode = config.value.defaultMode
        _chat.value = ChatUiState(running = true)
        runJob = viewModelScope.launch {
            try {
                val model = session.model ?: "default"
                val targets = router.resolveTargets(model)
                val steps = planStepDao.getForSession(session.id).map { PlanMappers.fromEntity(it) }
                val runner = BuildRunner(loop, projectStore, planStepDao)
                runner.run(
                    sessionId = session.id,
                    steps = steps,
                    model = model,
                    targets = targets,
                    agentConfig = config.value.agent,
                    strategy = strategy,
                    callbacks = object : BuildRunner.Callbacks {
                        override fun onStatus(step: PlanStep, status: StepStatus) {
                            viewModelScope.launch {
                                _planSteps.value = planStepDao.getForSession(session.id)
                            }
                        }
                    },
                )
                setSessionMode(AgentMode.BUILD)
                _chat.value = ChatUiState(running = false)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                _chat.value = ChatUiState(running = false, error = t.message)
            }
        }
    }
}