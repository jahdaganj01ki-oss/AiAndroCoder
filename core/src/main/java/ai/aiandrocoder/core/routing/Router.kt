package ai.aiandrocoder.core.routing

import ai.aiandrocoder.core.config.AccountConfig
import ai.aiandrocoder.core.config.ProviderConfig
import ai.aiandrocoder.core.config.RoutingStrategy
import kotlin.random.Random

/** Why the router picked (or could not pick) an account. */
enum class SelectionReason {
    MANUAL,
    FIRST_AVAILABLE,
    ROUND_ROBIN,
    WEIGHTED,
    BEST_ACCOUNT,
    FAILOVER_NEXT,
    NO_ACCOUNT_AVAILABLE
}

data class AccountSelection(
    val account: AccountConfig?,
    val reason: SelectionReason,
    /** Next round-robin cursor to persist for this provider. */
    val nextRoundRobinCursor: Int
)

/**
 * Pure account selection: (accounts, states, strategy, clock, randomness) in,
 * chosen account out. No network, no Android dependencies, fully unit-testable.
 */
object Router {

    fun select(
        provider: ProviderConfig,
        states: Map<String, AccountState>,
        strategy: RoutingStrategy,
        nowMs: Long,
        roundRobinCursor: Int = 0,
        random: Random = Random.Default,
        excludeAccountIds: Set<String> = emptySet()
    ): AccountSelection {
        val candidates = provider.enabledAccounts()
            .filter { it.id !in excludeAccountIds }
            .filter { (states[it.id] ?: AccountState(it.id)).isAvailable(nowMs) }
        if (candidates.isEmpty()) {
            return AccountSelection(null, SelectionReason.NO_ACCOUNT_AVAILABLE, roundRobinCursor)
        }
        return when (strategy) {
            RoutingStrategy.MANUAL -> {
                val manual = candidates.firstOrNull { it.id == provider.manualAccountId }
                if (manual != null) AccountSelection(manual, SelectionReason.MANUAL, roundRobinCursor)
                else AccountSelection(candidates.first(), SelectionReason.FIRST_AVAILABLE, roundRobinCursor)
            }
            RoutingStrategy.FAILOVER ->
                AccountSelection(candidates.first(), SelectionReason.FIRST_AVAILABLE, roundRobinCursor)
            RoutingStrategy.ROUND_ROBIN -> {
                val index = ((roundRobinCursor % candidates.size) + candidates.size) % candidates.size
                AccountSelection(candidates[index], SelectionReason.ROUND_ROBIN, index + 1)
            }
            RoutingStrategy.WEIGHTED -> {
                val totalWeight = candidates.sumOf { it.weight.coerceAtLeast(1) }
                var ticket = random.nextInt(totalWeight)
                val picked = candidates.first { account ->
                    ticket -= account.weight.coerceAtLeast(1)
                    ticket < 0
                }
                AccountSelection(picked, SelectionReason.WEIGHTED, roundRobinCursor)
            }
            RoutingStrategy.BEST_ACCOUNT -> {
                val picked = candidates.minWith(
                    compareBy<AccountConfig> { (states[it.id] ?: AccountState(it.id)).recentErrorRate }
                        .thenBy { (states[it.id] ?: AccountState(it.id)).recentAverageLatencyMs }
                )
                AccountSelection(picked, SelectionReason.BEST_ACCOUNT, roundRobinCursor)
            }
        }
    }

    /** Exponential backoff for retry [attempt] (0-based), capped at [maxMs]. */
    fun backoffMs(attempt: Int, baseMs: Long, maxMs: Long): Long {
        var delay = baseMs
        repeat(attempt) { delay = minOf(delay * 2, maxMs) }
        return minOf(delay, maxMs)
    }
}
