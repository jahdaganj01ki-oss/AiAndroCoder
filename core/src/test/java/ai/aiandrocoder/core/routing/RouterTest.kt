package ai.aiandrocoder.core.routing

import ai.aiandrocoder.core.config.AccountConfig
import ai.aiandrocoder.core.config.ProviderConfig
import ai.aiandrocoder.core.config.ProviderKind
import ai.aiandrocoder.core.config.RoutingSettings
import ai.aiandrocoder.core.config.RoutingStrategy
import ai.aiandrocoder.core.llm.ProviderError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RouterTest {

    private fun account(id: String, weight: Int = 100, enabled: Boolean = true) =
        AccountConfig(id = id, label = "Account $id", apiKeyRef = "ref-$id", weight = weight, enabled = enabled)

    private fun provider(accounts: List<AccountConfig>, manualAccountId: String? = null) = ProviderConfig(
        id = "p1",
        kind = ProviderKind.OPENROUTER,
        displayName = "OpenRouter",
        baseUrl = "https://openrouter.ai/api/v1",
        accounts = accounts,
        manualAccountId = manualAccountId
    )

    private val settings = RoutingSettings(cooldownMinutes = 5, circuitBreakerThreshold = 3, circuitBreakerMinutes = 10)

    @Test
    fun `round robin cycles through all accounts`() {
        val p = provider(listOf(account("a"), account("b"), account("c")))
        var cursor = 0
        val picked = mutableListOf<String>()
        repeat(7) {
            val selection = Router.select(p, emptyMap(), RoutingStrategy.ROUND_ROBIN, nowMs = 0, roundRobinCursor = cursor)
            picked += selection.account!!.id
            cursor = selection.nextRoundRobinCursor
        }
        assertEquals(listOf("a", "b", "c", "a", "b", "c", "a"), picked)
    }

    @Test
    fun `manual strategy always picks the chosen account`() {
        val p = provider(listOf(account("a"), account("b")), manualAccountId = "b")
        val selection = Router.select(p, emptyMap(), RoutingStrategy.MANUAL, nowMs = 0)
        assertEquals("b", selection.account!!.id)
        assertEquals(SelectionReason.MANUAL, selection.reason)
    }

    @Test
    fun `disabled and excluded accounts are never picked`() {
        val p = provider(listOf(account("a", enabled = false), account("b"), account("c")))
        val selection = Router.select(
            p, emptyMap(), RoutingStrategy.FAILOVER, nowMs = 0, excludeAccountIds = setOf("b")
        )
        assertEquals("c", selection.account!!.id)
    }

    @Test
    fun `weighted selection respects weights at ticket boundaries`() {
        val p = provider(listOf(account("a", weight = 300), account("b", weight = 100)))
        // Random with fixed seed: nextInt(400) must land in a's range 3 of 4 times statistically;
        // boundary check via a stub Random is more precise.
        val lowTicket = object : Random() {
            override fun nextBits(bitCount: Int): Int = 0
            override fun nextInt(until: Int): Int = 0
        }
        val highTicket = object : Random() {
            override fun nextBits(bitCount: Int): Int = 0
            override fun nextInt(until: Int): Int = until - 1
        }
        assertEquals("a", Router.select(p, emptyMap(), RoutingStrategy.WEIGHTED, 0, random = lowTicket).account!!.id)
        assertEquals("b", Router.select(p, emptyMap(), RoutingStrategy.WEIGHTED, 0, random = highTicket).account!!.id)
    }

    @Test
    fun `weighted selection distributes roughly by weight`() {
        val p = provider(listOf(account("a", weight = 300), account("b", weight = 100)))
        val random = Random(42)
        var aCount = 0
        repeat(4_000) {
            if (Router.select(p, emptyMap(), RoutingStrategy.WEIGHTED, 0, random = random).account!!.id == "a") aCount++
        }
        assertTrue("expected ~75% for a, was $aCount", aCount in 2_800..3_200)
    }

    @Test
    fun `best account prefers lowest error rate then lowest latency`() {
        val p = provider(listOf(account("a"), account("b"), account("c")))
        val states = mapOf(
            "a" to AccountState("a").recordSuccess(100, 0).recordFailure(ProviderError.Timeout(), 100, 0, settings),
            "b" to AccountState("b").recordSuccess(300, 0).recordSuccess(300, 0),
            "c" to AccountState("c").recordSuccess(50, 0).recordSuccess(50, 0)
        )
        val selection = Router.select(p, states, RoutingStrategy.BEST_ACCOUNT, nowMs = 0)
        assertEquals("c", selection.account!!.id)
    }

    @Test
    fun `cooldown after 429 excludes account until it expires`() {
        val p = provider(listOf(account("a"), account("b")))
        val rateLimited = AccountState("a").recordFailure(
            ProviderError.HttpError(429, "rate limited"), latencyMs = 10, nowMs = 1_000, settings = settings
        )
        assertTrue(rateLimited.isCoolingDown(1_000))
        val during = Router.select(p, mapOf("a" to rateLimited), RoutingStrategy.FAILOVER, nowMs = 1_000)
        assertEquals("b", during.account!!.id)
        val after = Router.select(
            p, mapOf("a" to rateLimited), RoutingStrategy.FAILOVER, nowMs = 1_000 + 5 * 60_000
        )
        assertEquals("a", after.account!!.id)
    }

    @Test
    fun `retry-after header overrides configured cooldown`() {
        val state = AccountState("a").recordFailure(
            ProviderError.HttpError(429, "rate limited", retryAfterMs = 120_000),
            latencyMs = 10, nowMs = 0, settings = settings
        )
        assertEquals(120_000L, state.cooldownUntilMs)
    }

    @Test
    fun `circuit breaker opens after three consecutive failures for ten minutes`() {
        var state = AccountState("a")
        repeat(3) { state = state.recordFailure(ProviderError.HttpError(500, "boom"), 10, nowMs = 0, settings = settings) }
        assertTrue(state.isCircuitOpen(0))
        assertEquals(10 * 60_000L, state.circuitOpenUntilMs)
        assertTrue(state.isAvailable(10 * 60_000L))
        // A success resets the failure streak.
        val recovered = state.recordSuccess(10, nowMs = 10 * 60_000L)
        assertEquals(0, recovered.consecutiveFailures)
    }

    @Test
    fun `no account available when all are cooling down`() {
        val p = provider(listOf(account("a")))
        val state = AccountState("a").recordFailure(
            ProviderError.HttpError(429, "rate limited"), 10, nowMs = 0, settings = settings
        )
        val selection = Router.select(p, mapOf("a" to state), RoutingStrategy.FAILOVER, nowMs = 0)
        assertNull(selection.account)
        assertEquals(SelectionReason.NO_ACCOUNT_AVAILABLE, selection.reason)
    }

    @Test
    fun `failover-worthy classification matches specification`() {
        assertTrue(ProviderError.HttpError(401, "x").isFailoverWorthy)
        assertTrue(ProviderError.HttpError(403, "x").isFailoverWorthy)
        assertTrue(ProviderError.HttpError(429, "x").isFailoverWorthy)
        assertTrue(ProviderError.HttpError(503, "x").isFailoverWorthy)
        assertTrue(ProviderError.Timeout().isFailoverWorthy)
        assertTrue(ProviderError.EmptyResponse().isFailoverWorthy)
        assertTrue(!ProviderError.HttpError(400, "x").isFailoverWorthy)
    }

    @Test
    fun `backoff grows exponentially and is capped`() {
        assertEquals(500L, Router.backoffMs(0, 500, 8_000))
        assertEquals(1_000L, Router.backoffMs(1, 500, 8_000))
        assertEquals(2_000L, Router.backoffMs(2, 500, 8_000))
        assertEquals(8_000L, Router.backoffMs(10, 500, 8_000))
    }
}
