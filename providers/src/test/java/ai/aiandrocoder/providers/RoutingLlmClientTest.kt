package ai.aiandrocoder.providers

import ai.aiandrocoder.core.config.AccountConfig
import ai.aiandrocoder.core.config.AliasTarget
import ai.aiandrocoder.core.config.AppConfig
import ai.aiandrocoder.core.config.ModelAlias
import ai.aiandrocoder.core.config.ProviderConfig
import ai.aiandrocoder.core.config.ProviderKind
import ai.aiandrocoder.core.config.RoutingSettings
import ai.aiandrocoder.core.config.RoutingStrategy
import ai.aiandrocoder.core.llm.ChatMessage
import ai.aiandrocoder.core.llm.ChatRequest
import ai.aiandrocoder.core.llm.ChatResponse
import ai.aiandrocoder.core.llm.ChatRole
import ai.aiandrocoder.core.llm.ConnectionTestResult
import ai.aiandrocoder.core.llm.LlmClient
import ai.aiandrocoder.core.llm.LlmResult
import ai.aiandrocoder.core.llm.ModelInfo
import ai.aiandrocoder.core.llm.ProviderError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutingLlmClientTest {

    /** Scripted fake: per account a queue of results; records every call. */
    private class FakeLlmClient : LlmClient {
        val scripts = mutableMapOf<String, ArrayDeque<LlmResult<ChatResponse>>>()
        val calls = mutableListOf<String>()

        fun script(accountId: String, vararg results: LlmResult<ChatResponse>) {
            scripts[accountId] = ArrayDeque(results.toList())
        }

        override suspend fun chat(
            provider: ProviderConfig,
            account: AccountConfig,
            request: ChatRequest
        ): LlmResult<ChatResponse> {
            calls += account.id
            val queue = scripts[account.id]
            return if (queue.isNullOrEmpty()) {
                LlmResult.Success(ChatResponse("ok from ${account.id}", request.model))
            } else queue.removeFirst()
        }

        override suspend fun listModels(
            provider: ProviderConfig,
            account: AccountConfig
        ): LlmResult<List<ModelInfo>> = LlmResult.Success(emptyList())

        override suspend fun testConnection(
            provider: ProviderConfig,
            account: AccountConfig
        ): ConnectionTestResult = ConnectionTestResult(success = true, latencyMs = 1)
    }

    private fun account(id: String) = AccountConfig(id = id, label = "Account $id", apiKeyRef = "ref-$id")

    private fun config(
        strategy: RoutingStrategy = RoutingStrategy.FAILOVER,
        retries: Int = 1,
        secondProvider: Boolean = false
    ): AppConfig {
        val providers = mutableListOf(
            ProviderConfig(
                id = "openrouter", kind = ProviderKind.OPENROUTER, displayName = "OpenRouter",
                baseUrl = "https://openrouter.ai/api/v1",
                accounts = listOf(account("a"), account("b"))
            )
        )
        val aliases = mutableMapOf(ModelAlias.DEFAULT to AliasTarget("openrouter", "model-free"))
        if (secondProvider) {
            providers += ProviderConfig(
                id = "nvidia-nim", kind = ProviderKind.NVIDIA_NIM, displayName = "NVIDIA NIM",
                baseUrl = "https://integrate.api.nvidia.com/v1",
                accounts = listOf(account("n1"))
            )
            aliases[ModelAlias.SMART] = AliasTarget("nvidia-nim", "model-smart")
        }
        return AppConfig(
            providers = providers,
            aliases = aliases,
            routing = RoutingSettings(globalStrategy = strategy, retriesPerAccount = retries)
        )
    }

    private val messages = listOf(ChatMessage(ChatRole.USER, "Hallo"))

    private fun routing(fake: FakeLlmClient, now: () -> Long = { 1_000L }) =
        RoutingLlmClient(fake, clock = now, sleeper = { })

    @Test
    fun `failover after 429 switches to next account and cools the first down`() = runTest {
        val fake = FakeLlmClient()
        fake.script("a", LlmResult.Failure(ProviderError.HttpError(429, "rate limited")))
        val client = routing(fake)
        val result = client.chat(config(), ModelAlias.DEFAULT, messages)
        assertTrue(result is LlmResult.Success)
        assertEquals("b", (result as LlmResult.Success).value.accountId)
        assertEquals(listOf("a", "b"), fake.calls)
        assertTrue(client.accountState("a").isCoolingDown(1_000L))
        assertEquals(1L, client.accountState("a").rateLimitCount)
        val log = client.requestLog.all()
        assertEquals(2, log.size)
        assertTrue(log.first().switchReason!!.contains("429"))
    }

    @Test
    fun `retry on same account after 5xx before switching`() = runTest {
        val fake = FakeLlmClient()
        fake.script(
            "a",
            LlmResult.Failure(ProviderError.HttpError(503, "unavailable")),
            LlmResult.Success(ChatResponse("recovered", "model-free"))
        )
        val client = routing(fake)
        val result = client.chat(config(), ModelAlias.DEFAULT, messages)
        assertTrue(result is LlmResult.Success)
        assertEquals("a", (result as LlmResult.Success).value.accountId)
        assertEquals(listOf("a", "a"), fake.calls)
    }

    @Test
    fun `round robin alternates accounts across calls`() = runTest {
        val fake = FakeLlmClient()
        val client = routing(fake)
        val cfg = config(strategy = RoutingStrategy.ROUND_ROBIN)
        val first = client.chat(cfg, ModelAlias.DEFAULT, messages)
        val second = client.chat(cfg, ModelAlias.DEFAULT, messages)
        val third = client.chat(cfg, ModelAlias.DEFAULT, messages)
        assertEquals("a", (first as LlmResult.Success).value.accountId)
        assertEquals("b", (second as LlmResult.Success).value.accountId)
        assertEquals("a", (third as LlmResult.Success).value.accountId)
    }

    @Test
    fun `circuit breaker skips account after three consecutive failures`() = runTest {
        val fake = FakeLlmClient()
        fake.script(
            "a",
            LlmResult.Failure(ProviderError.HttpError(500, "boom")),
            LlmResult.Failure(ProviderError.HttpError(500, "boom")),
            LlmResult.Failure(ProviderError.HttpError(500, "boom"))
        )
        val client = routing(fake)
        val cfg = config(retries = 0)
        repeat(3) { client.chat(cfg, ModelAlias.DEFAULT, messages) }
        assertTrue(client.accountState("a").isCircuitOpen(1_000L))
        fake.calls.clear()
        val result = client.chat(cfg, ModelAlias.DEFAULT, messages)
        assertTrue(result is LlmResult.Success)
        assertEquals(listOf("b"), fake.calls)
    }

    @Test
    fun `alias fallback chain moves to next provider when all accounts fail`() = runTest {
        val fake = FakeLlmClient()
        fake.script("a", LlmResult.Failure(ProviderError.HttpError(401, "unauthorized")))
        fake.script("b", LlmResult.Failure(ProviderError.HttpError(401, "unauthorized")))
        val client = routing(fake)
        val result = client.chat(config(retries = 0, secondProvider = true), ModelAlias.DEFAULT, messages)
        assertTrue(result is LlmResult.Success)
        val routed = (result as LlmResult.Success).value
        assertEquals("nvidia-nim", routed.providerId)
        assertEquals(ModelAlias.SMART, routed.aliasUsed)
    }

    @Test
    fun `non-failover error returns immediately without switching`() = runTest {
        val fake = FakeLlmClient()
        fake.script("a", LlmResult.Failure(ProviderError.HttpError(400, "bad request")))
        val client = routing(fake)
        val result = client.chat(config(), ModelAlias.DEFAULT, messages)
        assertTrue(result is LlmResult.Failure)
        assertEquals(listOf("a"), fake.calls)
    }

    @Test
    fun `empty response triggers failover`() = runTest {
        val fake = FakeLlmClient()
        fake.script("a", LlmResult.Failure(ProviderError.EmptyResponse()))
        val client = routing(fake)
        val result = client.chat(config(retries = 0), ModelAlias.DEFAULT, messages)
        assertTrue(result is LlmResult.Success)
        assertEquals("b", (result as LlmResult.Success).value.accountId)
    }
}
