package ai.aiandrocoder.providers

import ai.aiandrocoder.core.config.AppConfig
import ai.aiandrocoder.core.config.ModelAlias
import ai.aiandrocoder.core.config.RoutingStrategy
import ai.aiandrocoder.core.llm.ChatMessage
import ai.aiandrocoder.core.llm.ChatRequest
import ai.aiandrocoder.core.llm.ChatResponse
import ai.aiandrocoder.core.llm.LlmClient
import ai.aiandrocoder.core.llm.LlmResult
import ai.aiandrocoder.core.llm.ProviderError
import ai.aiandrocoder.core.routing.AccountState
import ai.aiandrocoder.core.routing.RequestLog
import ai.aiandrocoder.core.routing.RequestLogEntry
import ai.aiandrocoder.core.routing.Router
import kotlinx.coroutines.delay
import kotlin.random.Random

/** Successful routed chat plus the account that served it. */
data class RoutedChatResponse(
    val response: ChatResponse,
    val providerId: String,
    val accountId: String,
    val aliasUsed: ModelAlias
)

/**
 * Orchestrates one chat call across aliases, providers and accounts:
 * alias resolution, strategy-based account selection, retry with backoff on
 * the same account, failover to the next account and then to the next alias
 * of the fallback chain. Every attempt lands in the [RequestLog] and updates
 * the account state (cooldown after 429, circuit breaker after repeated
 * failures).
 */
class RoutingLlmClient(
    private val client: LlmClient,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
    private val random: Random = Random.Default
) {
    val requestLog = RequestLog()
    private val states = mutableMapOf<String, AccountState>()
    private val roundRobinCursors = mutableMapOf<String, Int>()

    fun accountState(accountId: String): AccountState = states[accountId] ?: AccountState(accountId)

    fun allAccountStates(): Map<String, AccountState> = states.toMap()

    /** Restores persisted account states (counters, cooldowns) at app start. */
    fun restoreStates(restored: Map<String, AccountState>) {
        states.clear()
        states.putAll(restored)
    }

    /**
     * Chats with one concrete provider/model (the per-project model choice),
     * reusing the alias machinery: account selection, retries and failover
     * across that provider's accounts work exactly as for an alias target.
     */
    suspend fun chatToModel(
        config: AppConfig,
        providerId: String,
        modelId: String,
        messages: List<ChatMessage>,
        temperature: Double? = null,
        maxTokens: Int? = null,
        tools: List<ai.aiandrocoder.core.llm.ToolDefinition> = emptyList(),
        toolChoice: String? = null
    ): LlmResult<RoutedChatResponse> {
        val directConfig = config.copy(
            aliases = mapOf(
                ModelAlias.CODER to ai.aiandrocoder.core.config.AliasTarget(
                    providerId = providerId,
                    modelId = modelId
                )
            ),
            aliasFallbackChain = listOf(ModelAlias.CODER)
        )
        return chat(directConfig, ModelAlias.CODER, messages, temperature, maxTokens, tools, toolChoice)
    }

    suspend fun chat(
        config: AppConfig,
        alias: ModelAlias,
        messages: List<ChatMessage>,
        temperature: Double? = null,
        maxTokens: Int? = null,
                tools: List<ai.aiandrocoder.core.llm.ToolDefinition> = emptyList(),
                toolChoice: String? = null
    ): LlmResult<RoutedChatResponse> {
        var lastError: ProviderError = ProviderError.Unknown("No provider configured for alias $alias")
        for (candidateAlias in config.aliasChain(alias)) {
            val target = config.aliases[candidateAlias] ?: continue
            val provider = config.provider(target.providerId) ?: continue
            val strategy = config.effectiveStrategy(candidateAlias, provider)
            val triedAccounts = mutableSetOf<String>()
            while (true) {
                val selection = Router.select(
                    provider = provider,
                    states = states,
                    strategy = strategy,
                    nowMs = clock(),
                    roundRobinCursor = roundRobinCursors[provider.id] ?: 0,
                    random = random,
                    excludeAccountIds = triedAccounts
                )
                roundRobinCursors[provider.id] = selection.nextRoundRobinCursor
                val account = selection.account ?: break
                triedAccounts += account.id
                val request = ChatRequest(model = target.modelId, messages = messages, temperature = temperature, maxTokens = maxTokens, tools = tools, toolChoice = toolChoice)
                var attempt = 0
                while (true) {
                    val startedAt = clock()
                    val result = client.chat(provider, account, request)
                    val latencyMs = clock() - startedAt
                    when (result) {
                        is LlmResult.Success -> {
                            states[account.id] = accountState(account.id).recordSuccess(latencyMs, clock())
                            requestLog.record(
                                RequestLogEntry(
                                    timestampMs = clock(),
                                    providerId = provider.id,
                                    accountId = account.id,
                                    accountLabel = account.label,
                                    modelId = target.modelId,
                                    latencyMs = latencyMs,
                                    success = true,
                                    switchReason = if (triedAccounts.size > 1) "Failover nach Fehler" else null
                                )
                            )
                            return LlmResult.Success(RoutedChatResponse(result.value, provider.id, account.id, candidateAlias))
                        }
                        is LlmResult.Failure -> {
                            lastError = result.error
                            states[account.id] = accountState(account.id)
                                .recordFailure(result.error, latencyMs, clock(), config.routing)
                            requestLog.record(
                                RequestLogEntry(
                                    timestampMs = clock(),
                                    providerId = provider.id,
                                    accountId = account.id,
                                    accountLabel = account.label,
                                    modelId = target.modelId,
                                    latencyMs = latencyMs,
                                    success = false,
                                    errorMessage = result.error.message,
                                    switchReason = switchReason(result.error)
                                )
                            )
                            if (!result.error.isFailoverWorthy) return LlmResult.Failure(result.error)
                            if (attempt < config.routing.retriesPerAccount && !isRateLimit(result.error)) {
                                attempt++
                                sleeper(Router.backoffMs(attempt - 1, config.routing.backoffBaseMs, config.routing.backoffMaxMs))
                                continue
                            }
                            break // next account
                        }
                    }
                }
                if (strategy == RoutingStrategy.MANUAL) break
            }
        }
        return LlmResult.Failure(lastError)
    }

    private fun isRateLimit(error: ProviderError): Boolean =
        error is ProviderError.HttpError && error.isRateLimit

    private fun switchReason(error: ProviderError): String = when {
        error is ProviderError.HttpError && error.isRateLimit -> "Rate-Limit (429), Account pausiert"
        error is ProviderError.HttpError -> "HTTP ${error.status}"
        error is ProviderError.Timeout -> "Timeout"
        error is ProviderError.EmptyResponse -> "Leere Antwort"
        error is ProviderError.NetworkError -> "Netzwerkfehler"
        else -> "Fehler"
    }
}
