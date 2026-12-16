package ai.aiandrocoder.providers

import ai.aiandrocoder.core.config.AccountConfig
import ai.aiandrocoder.core.config.ProviderConfig
import ai.aiandrocoder.core.config.ProviderKind
import ai.aiandrocoder.core.llm.ApiKeyProvider
import ai.aiandrocoder.core.llm.ChatMessage
import ai.aiandrocoder.core.llm.ChatRequest
import ai.aiandrocoder.core.llm.ChatRole
import ai.aiandrocoder.core.llm.LlmResult
import ai.aiandrocoder.core.llm.ProviderError
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiCompatibleClientTest {

    private val provider = ProviderConfig(
        id = "openrouter", kind = ProviderKind.OPENROUTER, displayName = "OpenRouter",
        baseUrl = "https://openrouter.ai/api/v1",
        accounts = listOf(AccountConfig(id = "a", label = "Main", apiKeyRef = "ref-a"))
    )
    private val account = provider.accounts.first()
    private val keys = ApiKeyProvider { "test-key" }

    private fun clientWith(engine: MockEngine) = OpenAiCompatibleClient(HttpClient(engine), keys)

    @Test
    fun `chat parses successful completion and sends bearer key`() = runTest {
        var authorization: String? = null
        val engine = MockEngine { request ->
            authorization = request.headers[HttpHeaders.Authorization]
            respond(
                content = """{"model":"m1","choices":[{"message":{"content":"Hallo!"}}],"usage":{"total_tokens":12}}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val result = clientWith(engine).chat(
            provider, account,
            ChatRequest(model = "m1", messages = listOf(ChatMessage(ChatRole.USER, "Hi")))
        )
        assertTrue(result is LlmResult.Success)
        assertEquals("Hallo!", (result as LlmResult.Success).value.content)
        assertEquals(12, result.value.usage?.totalTokens)
        assertEquals("Bearer test-key", authorization)
    }

    @Test
    fun `http 429 maps to rate limit error with retry-after`() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"error":{"message":"slow down"}}""",
                status = HttpStatusCode.TooManyRequests,
                headers = headersOf(HttpHeaders.RetryAfter, "30")
            )
        }
        val result = clientWith(engine).chat(
            provider, account,
            ChatRequest(model = "m1", messages = listOf(ChatMessage(ChatRole.USER, "Hi")))
        )
        assertTrue(result is LlmResult.Failure)
        val error = (result as LlmResult.Failure).error as ProviderError.HttpError
        assertEquals(429, error.status)
        assertEquals(30_000L, error.retryAfterMs)
        assertTrue(error.isFailoverWorthy)
    }

    @Test
    fun `empty choices map to empty response error`() = runTest {
        val engine = MockEngine {
            respond(content = """{"model":"m1","choices":[]}""", status = HttpStatusCode.OK)
        }
        val result = clientWith(engine).chat(
            provider, account,
            ChatRequest(model = "m1", messages = listOf(ChatMessage(ChatRole.USER, "Hi")))
        )
        assertTrue((result as LlmResult.Failure).error is ProviderError.EmptyResponse)
    }

    @Test
    fun `models list parses free filter inputs`() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"data":[
                    {"id":"deepseek/deepseek-chat:free","context_length":64000,"supported_parameters":["tools"]},
                    {"id":"openai/gpt-5","pricing":{"prompt":"0.001","completion":"0.002"}},
                    {"id":"meta/llama-free","pricing":{"prompt":"0","completion":"0"}}
                ]}""",
                status = HttpStatusCode.OK
            )
        }
        val result = clientWith(engine).listModels(provider, account)
        assertTrue(result is LlmResult.Success)
        val models = (result as LlmResult.Success).value
        assertEquals(3, models.size)
        assertEquals(64_000, models[0].contextLength)
        assertEquals(true, models[0].supportsTools)
        assertEquals(
            listOf("deepseek/deepseek-chat:free", "meta/llama-free"),
            ProviderRegistry.freeModels(models).map { it.id }
        )
    }

    @Test
    fun `missing api key fails without network call`() = runTest {
        val engine = MockEngine { error("must not be called") }
        val client = OpenAiCompatibleClient(HttpClient(engine), ApiKeyProvider { null })
        val result = client.chat(
            provider, account,
            ChatRequest(model = "m1", messages = listOf(ChatMessage(ChatRole.USER, "Hi")))
        )
        assertTrue(result is LlmResult.Failure)
    }
}
