package ai.aicoder.core

import ai.aicoder.data.AccountStats
import ai.aicoder.data.KeyStore
import ai.aicoder.data.StatsStore
import ai.aicoder.providers.ChatRequest
import ai.aicoder.providers.ChatResponse
import ai.aicoder.providers.ProviderAdapter
import ai.aicoder.providers.StreamEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** A resolved provider/account/model target for a request. */
data class RouteTarget(
    val provider: ProviderConfig,
    val account: AccountConfig,
    val model: String,
    val adapter: ProviderAdapter,
)

/**
 * Resolves aliases/models to an ordered list of [RouteTarget]s (fallback chain:
 * model -> provider -> account) and executes chat/stream with retry, cooldown,
 * account disabling and cost/quota enforcement.
 */
class Router(
    private val keyStore: KeyStore,
    private val registry: ProviderRegistry,
    private val stats: StatsStore,
    private val config: () -> AppConfig,
) {

    private var roundRobinCounter = 0

    /** Build the ordered candidate list for a request. */
    suspend fun resolveTargets(
        modelOrAlias: String,
        providerOverride: String? = null,
        modelOverride: String? = null,
    ): List<RouteTarget> {
        val cfg = config()
        val statsMap = stats.all()
        val now = System.currentTimeMillis()

        val orderedProviders = LinkedHashSet<String>()
        val model = modelOverride ?: modelOrAlias

        // Primary provider: explicit override, else alias binding, else first provider.
        val primaryProvider = providerOverride
            ?: cfg.aliases[modelOrAlias]?.providerId
            ?: cfg.providers.firstOrNull()?.id

        primaryProvider?.let { orderedProviders.add(it) }
        // Append fallback chain aliases (model -> provider -> account).
        cfg.routing.fallbackChain.forEach { aliasName ->
            cfg.aliases[aliasName]?.providerId?.let { orderedProviders.add(it) }
        }

        val targets = ArrayList<RouteTarget>()
        for (providerId in orderedProviders) {
            val provider = cfg.providers.firstOrNull { it.id == providerId } ?: continue
            val modelForProvider = if (providerId == primaryProvider) model else
                cfg.aliases[modelOrAlias]?.takeIf { it.providerId == providerId }?.model ?: model
            val orderedAccounts = orderAccounts(provider, cfg.routing.strategy, statsMap, now)
            for (account in orderedAccounts) {
                val st = statsMap[account.id]
                if (account.enabled.not()) continue
                if (st?.disabled == true) continue
                if (st?.cooldownUntilMillis?.let { it > now } == true) continue
                if (account.costLimit > 0 && (st?.cost ?: 0.0) >= account.costLimit) continue
                val key = keyStore.getKey(account.id) ?: continue
                targets.add(RouteTarget(provider, account, modelForProvider, registry.adapterFor(provider, key)))
            }
        }
        return targets
    }

    private fun orderAccounts(
        provider: ProviderConfig,
        strategy: RoutingStrategy,
        statsMap: Map<String, AccountStats>,
        now: Long,
    ): List<AccountConfig> = when (strategy) {
        RoutingStrategy.FAILOVER ->
            provider.accounts.sortedByDescending { it.weight }

        RoutingStrategy.ROUND_ROBIN -> {
            val list = provider.accounts.sortedByDescending { it.weight }
            if (list.isEmpty()) list else {
                val shift = ((roundRobinCounter++ % list.size) + list.size) % list.size
                list.drop(shift) + list.take(shift)
            }
        }

        RoutingStrategy.LEAST_USED ->
            provider.accounts.sortedBy { statsMap[it.id]?.requests ?: 0L }
    }

    /** Execute a non-streaming chat with failover/retry. */
    suspend fun chat(request: ChatRequest, targets: List<RouteTarget>): ChatResponse {
        require(targets.isNotEmpty()) { "No available account for request" }
        var lastError: Throwable? = null
        for (target in targets) {
            try {
                val response = target.adapter.chat(request.copy(model = target.model))
                stats.recordUsage(target.account.id, response.promptTokens, response.completionTokens, 0.0)
                return response
            } catch (t: Throwable) {
                lastError = t
                handleFailure(target, t)
            }
        }
        throw lastError ?: ProviderException(ErrorKind.UNKNOWN, "All accounts failed")
    }

    /** Execute a streaming chat with failover before first delta. */
    fun stream(request: ChatRequest, targets: List<RouteTarget>): Flow<StreamEvent> = flow {
        require(targets.isNotEmpty()) { "No available account for request" }
        var lastError: Throwable? = null
        for (target in targets) {
            var emitted = false
            var failed = false
            target.adapter.stream(request.copy(model = target.model)).collect { event ->
                when (event) {
                    is StreamEvent.Delta -> {
                        emitted = true
                        emit(event)
                    }

                    is StreamEvent.Done -> {
                        stats.recordUsage(
                            target.account.id,
                            event.response.promptTokens,
                            event.response.completionTokens,
                            0.0,
                        )
                        emit(event)
                    }

                    is StreamEvent.Error -> {
                        if (!emitted) {
                            failed = true
                            lastError = event.error
                            handleFailure(target, event.error)
                        } else {
                            emit(event)
                        }
                    }
                }
            }
            if (!failed) return@flow
        }
        emit(StreamEvent.Error(lastError ?: ProviderException(ErrorKind.UNKNOWN, "All accounts failed")))
    }

    private suspend fun handleFailure(target: RouteTarget, error: Throwable) {
        val kind = (error as? ProviderException)?.kind ?: ErrorKind.UNKNOWN
        AppLog.w("Account ${target.account.id} failed: $kind")
        when {
            ErrorClassification.shouldDisableAccount(kind) ->
                stats.setDisabled(target.account.id, true)

            ErrorClassification.isRetryable(kind) -> {
                val cooldown = when (kind) {
                    ErrorKind.RATE_LIMIT -> 60_000L
                    else -> 15_000L
                }
                stats.setCooldown(target.account.id, System.currentTimeMillis() + cooldown)
            }
        }
    }
}