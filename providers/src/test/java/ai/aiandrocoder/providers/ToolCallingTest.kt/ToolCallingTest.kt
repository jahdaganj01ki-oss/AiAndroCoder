package ai.aiandrocoder.providers

import ai.aiandrocoder.core.config.AccountConfig
import ai.aiandrocoder.core.config.ProviderConfig
import ai.aiandrocoder.core.config.ProviderKind
import ai.aiandrocoder.core.llm.ApiKeyProvider
import ai.aiandrocoder.core.llm.ChatMessage
import ai.aiandrocoder.core.llm.ChatRequest
import ai.aiandrocoder.core.llm.ChatRole
import ai.aiandrocoder.core.llm.LlmResult
import ai.aiandrocoder.core.llm.ModelInfo
import ai.aiandrocoder.core.llm.ProviderError
import ai.aiandrocoder.core.llm.ToolCall
import ai.aiandrocoder.core.llm.ToolDefinition
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCallingTest {

    private val provider = ProviderConfig(
        id = "openrouter", kind = ProviderKind.OPENROUTER, displayName = "OpenRouter",
        baseUrl = "https://openrouter.ai/api/v1",
        accounts = listOf(AccountConfig(id = "a", label = "Main", apiKeyRef = "ref-a"))
    )
    private val account = provider.accounts.first()
    private val keys = ApiKeyProvider { "test-key" }

    private fun clientWith(engine: MockEngine) = OpenAiCompatibleClient(HttpClient(engine), keys)

    private fun HttpRequestData.bodyText(): String = (body as TextContent).text

    private val writeFileTool = ToolDefinition(
        name = "write_file",
        description = "Write a file in the project",
        parameters = Json.parseToJsonElement(
            """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}"""
        )
    )

    @Test
    fun `tool call with empty text is a success not an empty response`() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"model":"m1","choices":[{"finish_reason":"tool_calls","message":{"content":null,"tool_calls":[{"id":"call_1","type":"function","function":{"name":"write_file","arguments":"{\"path\":\"MainActivity.kt\"}"}}]}}]}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val result = clientWith(engine).chat(
            provider, account,
            ChatRequest(
                model = "m1",
                messages = listOf(ChatMessage(ChatRole.USER, "Baue eine App")),
                tools = listOf(writeFileTool)
            )
        )
        assertTrue(result is LlmResult.Success)
        val value = (result as LlmResult.Success).value
        assertEquals("", value.content)
        assertEquals("tool_calls", value.finishReason)
        assertEquals(1, value.toolCalls.size)
        assertEquals("write_file", value.toolCalls[0].name)
        assertEquals("""{"path":"MainActivity.kt"}""", value.toolCalls[0].argumentsJson)
    }

    @Test
    fun `request serializes tools and tool choice in openai wire format`() = runTest {
        var sentBody = ""
        val engine = MockEngine { request ->
            sentBody = request.bodyText()
            respond(
                content = """{"model":"m1","choices":[{"message":{"content":"ok"}}]}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        clientWith(engine).chat(
            provider, account,
            ChatRequest(
                model = "m1",
                messages = listOf(ChatMessage(ChatRole.USER, "Hi")),
                tools = listOf(writeFileTool),
                toolChoice = "auto"
            )
        )
        assertTrue(sentBody.contains(""""type":"function""""))
        assertTrue(sentBody.contains(""""name":"write_file""""))
        assertTrue(sentBody.contains(""""tool_choice":"auto""""))
    }

    @Test
    fun `tool result message round-trips tool call id`() = runTest {
        var sentBody = ""
        val engine = MockEngine { request ->
            sentBody = request.bodyText()
            respond(
                content = """{"model":"m1","choices":[{"message":{"content":"Fertig."}}]}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        clientWith(engine).chat(
            provider, account,
            ChatRequest(
                model = "m1",
                messages = listOf(
                    ChatMessage(ChatRole.USER, "Baue eine App"),
                    ChatMessage(
                        ChatRole.ASSISTANT, "",
                        toolCalls = listOf(ToolCall("call_1", "write_file", """{"path":"a.kt"}"""))
                    ),
                    ChatMessage(ChatRole.TOOL, "written", toolCallId = "call_1")
                ),
                tools = listOf(writeFileTool)
            )
        )
        assertTrue(sentBody.contains(""""tool_call_id":"call_1""""))
        assertTrue(sentBody.contains(""""tool_calls""""))
    }

    @Test
    fun `blank answer without tool calls stays empty response`() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"model":"m1","choices":[{"message":{"content":""}}]}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val result = clientWith(engine).chat(
            provider, account,
            ChatRequest(model = "m1", messages = listOf(ChatMessage(ChatRole.USER, "Hi")))
        )
        assertTrue((result as LlmResult.Failure).error is ProviderError.EmptyResponse)
    }

    @Test
    fun `unknown tool support still allows trying`() {
        assertTrue(ModelInfo(id = "nvidia-model", supportsTools = null).canUseTools)
        assertTrue(ModelInfo(id = "m", supportsTools = true).canUseTools)
        assertFalse(ModelInfo(id = "m", supportsTools = false).canUseTools)
    }
}
