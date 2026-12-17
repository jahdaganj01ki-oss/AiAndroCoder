package ai.aiandrocoder.ui.providers

import ai.aiandrocoder.core.config.AccountConfig
import ai.aiandrocoder.core.config.AliasTarget
import ai.aiandrocoder.core.config.AppConfig
import ai.aiandrocoder.core.config.ModelAlias
import ai.aiandrocoder.core.config.ProviderConfig
import ai.aiandrocoder.core.config.ProviderKind
import ai.aiandrocoder.core.config.RoutingSettings
import ai.aiandrocoder.core.config.RoutingStrategy
import ai.aiandrocoder.core.llm.ChatMessage
import ai.aiandrocoder.core.llm.ChatRole
import ai.aiandrocoder.core.llm.ConnectionTestResult
import ai.aiandrocoder.core.llm.LlmResult
import ai.aiandrocoder.core.llm.ModelInfo
import ai.aiandrocoder.core.routing.AccountState
import ai.aiandrocoder.core.routing.RequestLogEntry
import ai.aiandrocoder.providers.ProviderRegistry
import ai.aiandrocoder.providers.RoutedChatResponse
import ai.aiandrocoder.ui.AppDependencies
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatExchange(
    val userText: String,
    val answer: String? = null,
    val error: String? = null,
    val servedBy: String? = null
)

data class ProvidersUiState(
    val config: AppConfig = AppConfig(),
    val accountStates: Map<String, AccountState> = emptyMap(),
    val testResults: Map<String, ConnectionTestResult> = emptyMap(),
    val testingAccounts: Set<String> = emptySet(),
    val modelsByProvider: Map<String, List<ModelInfo>> = emptyMap(),
    val loadingModelsFor: String? = null,
    val modelsError: String? = null,
    val chatHistory: List<ChatExchange> = emptyList(),
    val chatBusy: Boolean = false,
    val requestLog: List<RequestLogEntry> = emptyList(),
    val loaded: Boolean = false,
    val actionError: String? = null
) {
    val onboardingNeeded: Boolean
        get() = loaded && config.providers.none { it.accounts.isNotEmpty() }
}

class ProvidersViewModel(private val deps: AppDependencies) : ViewModel() {

    private val _state = MutableStateFlow(ProvidersUiState())
    val state: StateFlow<ProvidersUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            deps.secretStore.loadCache()
            val persistedStates = deps.statsStore.current()
            deps.routingClient.restoreStates(persistedStates)
            _state.update { it.copy(accountStates = persistedStates) }
            deps.configRepository.config.collect { config ->
                _state.update { it.copy(config = config, loaded = true) }
            }
        }
    }

    // --- Providers & accounts -------------------------------------------------

    fun addProvider(kind: ProviderKind, baseUrl: String?) {
        viewModelScope.launch {
            deps.configRepository.update { config ->
                val suffix = if (config.providers.any { it.kind == kind }) "-${config.providers.count { it.kind == kind } + 1}" else ""
                val provider = ProviderRegistry.createProvider(kind, baseUrl?.takeIf { it.isNotBlank() }, suffix)
                config.copy(providers = config.providers + provider)
            }
        }
    }

    fun deleteProvider(providerId: String) {
        viewModelScope.launch {
            val removed = _state.value.config.provider(providerId)
            removed?.accounts?.forEach { deps.secretStore.remove(it.apiKeyRef) }
            deps.configRepository.update { config ->
                config.copy(
                    providers = config.providers.filterNot { it.id == providerId },
                    aliases = config.aliases.filterValues { it.providerId != providerId }
                )
            }
        }
    }

    fun addAccount(providerId: String, label: String, apiKey: String, weight: Int = AccountConfig.DEFAULT_WEIGHT) {
        viewModelScope.launch {
            val accountId = UUID.randomUUID().toString()
            val ref = "secret-$accountId"
            // A storage failure must surface as an error, never crash the app.
            val stored = runCatching { deps.secretStore.put(ref, apiKey.trim()) }
            if (stored.isFailure) {
                _state.update {
                    it.copy(actionError = "API-Key konnte nicht gespeichert werden: ${stored.exceptionOrNull()?.message ?: "unbekannter Fehler"}")
                }
                return@launch
            }
            _state.update { it.copy(actionError = null) }
            deps.configRepository.update { config ->
                config.copy(
                    providers = config.providers.map { provider ->
                        if (provider.id != providerId) provider
                        else provider.copy(
                            accounts = provider.accounts + AccountConfig(
                                id = accountId,
                                label = label.ifBlank { "Account ${provider.accounts.size + 1}" },
                                apiKeyRef = ref,
                                weight = weight
                            )
                        )
                    }
                )
            }
        }
    }

    fun deleteAccount(providerId: String, accountId: String) {
        viewModelScope.launch {
            _state.value.config.provider(providerId)?.account(accountId)?.let {
                deps.secretStore.remove(it.apiKeyRef)
            }
            deps.configRepository.update { config ->
                config.copy(
                    providers = config.providers.map { provider ->
                        if (provider.id != providerId) provider
                        else provider.copy(accounts = provider.accounts.filterNot { it.id == accountId })
                    }
                )
            }
        }
    }

    fun setAccountEnabled(providerId: String, accountId: String, enabled: Boolean) =
        updateAccount(providerId, accountId) { it.copy(enabled = enabled) }

    fun setAccountWeight(providerId: String, accountId: String, weight: Int) =
        updateAccount(providerId, accountId) { it.copy(weight = weight.coerceIn(1, 1_000)) }

    private fun updateAccount(providerId: String, accountId: String, transform: (AccountConfig) -> AccountConfig) {
        viewModelScope.launch {
            deps.configRepository.update { config ->
                config.copy(
                    providers = config.providers.map { provider ->
                        if (provider.id != providerId) provider
                        else provider.copy(
                            accounts = provider.accounts.map { if (it.id == accountId) transform(it) else it }
                        )
                    }
                )
            }
        }
    }

    fun maskedKey(account: AccountConfig): String {
        val key = deps.secretStore.getCached(account.apiKeyRef) ?: return "••••"
        return if (key.length <= 4) "••••" else "••••${key.takeLast(4)}"
    }

    // --- Connection test & models ---------------------------------------------

    fun testConnection(provider: ProviderConfig, account: AccountConfig) {
        viewModelScope.launch {
            _state.update { it.copy(testingAccounts = it.testingAccounts + account.id) }
            val result = deps.llmClient.testConnection(provider, account)
            _state.update {
                it.copy(
                    testingAccounts = it.testingAccounts - account.id,
                    testResults = it.testResults + (account.id to result)
                )
            }
        }
    }

    fun loadModels(provider: ProviderConfig) {
        val account = provider.enabledAccounts().firstOrNull() ?: provider.accounts.firstOrNull() ?: return
        viewModelScope.launch {
            _state.update { it.copy(loadingModelsFor = provider.id, modelsError = null) }
            when (val result = deps.llmClient.listModels(provider, account)) {
                is LlmResult.Success -> _state.update {
                    it.copy(
                        loadingModelsFor = null,
                        modelsByProvider = it.modelsByProvider + (provider.id to result.value)
                    )
                }
                is LlmResult.Failure -> _state.update {
                    it.copy(loadingModelsFor = null, modelsError = result.error.message)
                }
            }
        }
    }

    fun assignAlias(alias: ModelAlias, providerId: String, modelId: String) {
        viewModelScope.launch {
            deps.configRepository.update { config ->
                config.copy(aliases = config.aliases + (alias to AliasTarget(providerId, modelId)))
            }
        }
    }

    // --- Routing settings ------------------------------------------------------

    fun setGlobalStrategy(strategy: RoutingStrategy) {
        viewModelScope.launch {
            deps.configRepository.update { it.copy(routing = it.routing.copy(globalStrategy = strategy)) }
        }
    }

    fun setProviderStrategy(providerId: String, strategy: RoutingStrategy?) {
        viewModelScope.launch {
            deps.configRepository.update { config ->
                config.copy(
                    providers = config.providers.map {
                        if (it.id == providerId) it.copy(strategyOverride = strategy) else it
                    }
                )
            }
        }
    }

    fun setManualAccount(providerId: String, accountId: String?) {
        viewModelScope.launch {
            deps.configRepository.update { config ->
                config.copy(
                    providers = config.providers.map {
                        if (it.id == providerId) it.copy(manualAccountId = accountId) else it
                    }
                )
            }
        }
    }

    fun setRoutingSettings(settings: RoutingSettings) {
        viewModelScope.launch {
            deps.configRepository.update { it.copy(routing = settings) }
        }
    }

    // --- Test chat --------------------------------------------------------------

    fun sendTestChat(alias: ModelAlias, text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(chatBusy = true, chatHistory = it.chatHistory + ChatExchange(text)) }
            val messages = listOf(
                ChatMessage(ChatRole.SYSTEM, "Du bist ein hilfreicher Assistent. Antworte kurz auf Deutsch."),
                ChatMessage(ChatRole.USER, text)
            )
            val result = deps.routingClient.chat(_state.value.config, alias, messages)
            val states = deps.routingClient.allAccountStates()
            deps.statsStore.save(states)
            _state.update { state ->
                val exchange = when (result) {
                    is LlmResult.Success -> state.chatHistory.last().copy(
                        answer = result.value.response.content,
                        servedBy = servedByLabel(result.value)
                    )
                    is LlmResult.Failure -> state.chatHistory.last().copy(error = result.error.message)
                }
                state.copy(
                    chatBusy = false,
                    chatHistory = state.chatHistory.dropLast(1) + exchange,
                    accountStates = states,
                    requestLog = deps.routingClient.requestLog.latest(50)
                )
            }
        }
    }

    private fun servedByLabel(routed: RoutedChatResponse): String {
        val config = _state.value.config
        val providerName = config.provider(routed.providerId)?.displayName ?: routed.providerId
        val accountLabel = config.provider(routed.providerId)?.account(routed.accountId)?.label ?: routed.accountId
        return "$providerName · $accountLabel · ${routed.response.model}"
    }
}
