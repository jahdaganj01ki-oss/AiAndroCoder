package ai.aiandrocoder.core.routing

import ai.aiandrocoder.core.config.RoutingSettings
import ai.aiandrocoder.core.llm.ProviderError
import kotlinx.serialization.Serializable

/** One recorded attempt outcome, kept for the BEST_ACCOUNT sliding window. */
@Serializable
data class AttemptOutcome(
    val success: Boolean,
    val latencyMs: Long
)

/**
 * Runtime state of one account: counters, cooldown and circuit breaker.
 * Pure value object; [recordOutcome] returns the next state.
 */
@Serializable
data class AccountState(
    val accountId: String,
    val requestCount: Long = 0,
    val errorCount: Long = 0,
    val rateLimitCount: Long = 0,
    val consecutiveFailures: Int = 0,
    val cooldownUntilMs: Long = 0,
    val circuitOpenUntilMs: Long = 0,
    val lastUsedMs: Long = 0,
    val recentOutcomes: List<AttemptOutcome> = emptyList()
) {
    fun isAvailable(nowMs: Long): Boolean =
        nowMs >= cooldownUntilMs && nowMs >= circuitOpenUntilMs

    fun isCoolingDown(nowMs: Long): Boolean = nowMs < cooldownUntilMs

    fun isCircuitOpen(nowMs: Long): Boolean = nowMs < circuitOpenUntilMs

    /** Error rate over the sliding window; 0.0 when nothing recorded yet. */
    val recentErrorRate: Double
        get() = if (recentOutcomes.isEmpty()) 0.0
        else recentOutcomes.count { !it.success }.toDouble() / recentOutcomes.size

    /** Average latency over successful attempts in the window; MAX_VALUE when none. */
    val recentAverageLatencyMs: Double
        get() {
            val successes = recentOutcomes.filter { it.success }
            return if (successes.isEmpty()) Double.MAX_VALUE
            else successes.sumOf { it.latencyMs }.toDouble() / successes.size
        }

    fun recordSuccess(latencyMs: Long, nowMs: Long): AccountState = copy(
        requestCount = requestCount + 1,
        consecutiveFailures = 0,
        lastUsedMs = nowMs,
        recentOutcomes = (recentOutcomes + AttemptOutcome(true, latencyMs)).takeLast(WINDOW_SIZE)
    )

    fun recordFailure(error: ProviderError, latencyMs: Long, nowMs: Long, settings: RoutingSettings): AccountState {
        val failures = consecutiveFailures + 1
        val rateLimited = error is ProviderError.HttpError && error.isRateLimit
        val cooldownMs = if (rateLimited) {
            error.retryAfterMs ?: settings.cooldownMinutes * 60_000
        } else 0L
        val circuitMs = if (failures >= settings.circuitBreakerThreshold) {
            settings.circuitBreakerMinutes * 60_000
        } else 0L
        return copy(
            requestCount = requestCount + 1,
            errorCount = errorCount + 1,
            rateLimitCount = rateLimitCount + if (rateLimited) 1 else 0,
            consecutiveFailures = failures,
            cooldownUntilMs = maxOf(cooldownUntilMs, nowMs + cooldownMs),
            circuitOpenUntilMs = maxOf(circuitOpenUntilMs, nowMs + circuitMs),
            lastUsedMs = nowMs,
            recentOutcomes = (recentOutcomes + AttemptOutcome(false, latencyMs)).takeLast(WINDOW_SIZE)
        )
    }

    companion object {
        const val WINDOW_SIZE: Int = 20
    }
}
