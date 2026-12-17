package ai.aiandrocoder.providers

import ai.aiandrocoder.core.config.AccountConfig
import ai.aiandrocoder.core.config.ProviderConfig
import ai.aiandrocoder.core.llm.ApiKeyProvider
import ai.aiandrocoder.core.llm.ChatRequest
import ai.aiandrocoder.core.llm.ChatResponse
import ai.aiandrocoder.core.llm.ConnectionTestResult
import ai.aiandrocoder.core.llm.LlmClient
import ai.aiandrocoder.core.llm.LlmResult
import ai.aiandrocoder.core.llm.ModelInfo
import ai.aiandrocoder.core.llm.ProviderError
import ai.aiandrocoder.core.llm.TokenUsage
import ai.aiandrocoder.core.llm.ToolCall
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import java.io.IOException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * OpenAI-compatible chat client used for NVIDIA NIM, OpenRouter, Kilo Gateway
 * and generic endpoints. All failures are classified into [ProviderError];
 * API keys are only ever sent in the Authorization header, never logged.
 */
class OpenAiCompatibleClient(
    private val httpClient: HttpClient,
    private val apiKeyProvider: ApiKeyProvider,
    private val clock: () -> Long = System::currentTimeMillis
) : LlmClient {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun chat(
        provider: ProviderConfig,
        account: AccountConfig,
        request: ChatRequest
    ): LlmResult<ChatResponse> {
        val apiKey = apiKeyProvider.apiKeyFor(account)
            ?: return LlmResult.Failure(ProviderError.Unknown("No API key stored for account '${account.label}'"))
        return try {
            val response = httpClient.post("${provider.baseUrl.trimEnd('/')}/chat/completions") {
                header(HttpHeaders.Authorization, "Bearer $apiKey")
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(ChatRequestWire.serializer(), request.toWire()))
            }
            if (!response.status.isSuccess()) return LlmResult.Failure(httpError(response))
            val payload = json.decodeFromString<ChatCompletionResponse>(response.bodyAsText())
            val choice = payload.choices.firstOrNull()
            val content = choice?.message?.content.orEmpty()
            val toolCalls = choice?.message?.toolCalls.orEmpty().mapNotNull { it.toToolCall() }
            if (content.isBlank() && toolCalls.isEmpty()) {
                LlmResult.Failure(ProviderError.EmptyResponse())
            } else {
                LlmResult.Success(
                    ChatResponse(
                        content = content,
                        model = payload.model ?: request.model,
                        usage = payload.usage,
                        toolCalls = toolCalls,
                        finishReason = choice?.finishReason
                    )
                )
            }
        } catch (e: HttpRequestTimeoutException) {
            LlmResult.Failure(ProviderError.Timeout(e.message ?: "Request timed out"))
        } catch (e: IOException) {
            LlmResult.Failure(ProviderError.NetworkError(e.message ?: "Network error"))
        } catch (e: Exception) {
            LlmResult.Failure(ProviderError.Unknown(e.message ?: "Unexpected error"))
        }
    }

    override suspend fun listModels(
        provider: ProviderConfig,
        account: AccountConfig
    ): LlmResult<List<ModelInfo>> {
        val apiKey = apiKeyProvider.apiKeyFor(account)
            ?: return LlmResult.Failure(ProviderError.Unknown("No API key stored for account '${account.label}'"))
        return try {
            val response = httpClient.get("${provider.baseUrl.trimEnd('/')}/models") {
                header(HttpHeaders.Authorization, "Bearer $apiKey")
            }
            if (!response.status.isSuccess()) return LlmResult.Failure(httpError(response))
            val payload = json.decodeFromString<ModelListResponse>(response.bodyAsText())
            LlmResult.Success(payload.data.map { it.toModelInfo() })
        } catch (e: HttpRequestTimeoutException) {
            LlmResult.Failure(ProviderError.Timeout(e.message ?: "Request timed out"))
        } catch (e: IOException) {
            LlmResult.Failure(ProviderError.NetworkError(e.message ?: "Network error"))
        } catch (e: Exception) {
            LlmResult.Failure(ProviderError.Unknown(e.message ?: "Unexpected error"))
        }
    }

    override suspend fun testConnection(
        provider: ProviderConfig,
        account: AccountConfig
    ): ConnectionTestResult {
        val startedAt = clock()
        return when (val result = listModels(provider, account)) {
            is LlmResult.Success -> ConnectionTestResult(
                success = true,
                latencyMs = clock() - startedAt,
                modelCount = result.value.size
            )
            is LlmResult.Failure -> ConnectionTestResult(
                success = false,
                latencyMs = clock() - startedAt,
                error = result.error
            )
        }
    }

    private suspend fun httpError(response: HttpResponse): ProviderError.HttpError {
        val retryAfterMs = response.headers[HttpHeaders.RetryAfter]?.toLongOrNull()?.times(1_000)
        val body = runCatching { response.bodyAsText() }.getOrDefault("")
        val message = runCatching {
            json.decodeFromString<ErrorResponse>(body).error?.message
        }.getOrNull() ?: "HTTP ${response.status.value}"
        return ProviderError.HttpError(response.status.value, message, retryAfterMs)
    }

    private fun ChatRequest.toWire(): ChatRequestWire = ChatRequestWire(
        model = model,
        messages = messages.map { message ->
            MessageWire(
                role = when (message.role) {
                    ai.aiandrocoder.core.llm.ChatRole.SYSTEM -> "system"
                    ai.aiandrocoder.core.llm.ChatRole.USER -> "user"
                    ai.aiandrocoder.core.llm.ChatRole.ASSISTANT -> "assistant"
                    ai.aiandrocoder.core.llm.ChatRole.TOOL -> "tool"
                },
                content = message.content.ifBlank { null },
                toolCalls = message.toolCalls.map { call ->
                    ToolCallWire(id = call.id, function = FunctionCallWire(call.name, call.argumentsJson))
                }.ifEmpty { null },
                toolCallId = message.toolCallId
            )
        },
        temperature = temperature,
        maxTokens = maxTokens,
        tools = tools.map { tool ->
            ToolWire(function = FunctionWire(tool.name, tool.description, tool.parameters))
        }.ifEmpty { null },
        toolChoice = toolChoice
    )

    @Serializable
    private data class ChatRequestWire(
        val model: String,
        val messages: List<MessageWire>,
        val temperature: Double? = null,
        @SerialName("max_tokens") val maxTokens: Int? = null,
        val tools: List<ToolWire>? = null,
        @SerialName("tool_choice") val toolChoice: String? = null
    )

    @Serializable
    private data class MessageWire(
        val role: String,
        val content: String? = null,
        @SerialName("tool_calls") val toolCalls: List<ToolCallWire>? = null,
        @SerialName("tool_call_id") val toolCallId: String? = null
    )

    @Serializable
    private data class ToolWire(
        @kotlinx.serialization.EncodeDefault val type: String = "function",
        val function: FunctionWire
    )

    @Serializable
    private data class FunctionWire(val name: String, val description: String, val parameters: JsonElement)

    @Serializable
    private data class ToolCallWire(
        val id: String? = null,
        @kotlinx.serialization.EncodeDefault val type: String = "function",
        val function: FunctionCallWire? = null
    ) {
        fun toToolCall(): ToolCall? {
            val fn = function ?: return null
            val name = fn.name?.takeIf { it.isNotBlank() } ?: return null
            return ToolCall(id = id ?: "", name = name, argumentsJson = fn.arguments ?: "{}")
        }
    }

    @Serializable
    private data class FunctionCallWire(val name: String? = null, val arguments: String? = null)

    @Serializable
    private data class ChatCompletionResponse(
        val model: String? = null,
        val choices: List<Choice> = emptyList(),
        val usage: TokenUsage? = null
    ) {
        @Serializable
        data class Choice(
            val message: Message? = null,
            @SerialName("finish_reason") val finishReason: String? = null
        )

        @Serializable
        data class Message(
            val content: String? = null,
            @SerialName("tool_calls") val toolCalls: List<ToolCallWire>? = null
        )
    }

    @Serializable
    private data class ModelListResponse(val data: List<ModelEntry> = emptyList())

    @Serializable
    private data class ModelEntry(
        val id: String,
        @SerialName("context_length") val contextLength: Int? = null,
        val pricing: Pricing? = null,
        @SerialName("supported_parameters") val supportedParameters: List<String>? = null
    ) {
        fun toModelInfo(): ModelInfo = ModelInfo(
            id = id,
            contextLength = contextLength,
            supportsTools = supportedParameters?.contains("tools"),
            isFree = id.endsWith(":free") || pricing?.isZero() == true
        )
    }

    @Serializable
    private data class Pricing(val prompt: String? = null, val completion: String? = null) {
        fun isZero(): Boolean =
            (prompt?.toDoubleOrNull() ?: -1.0) == 0.0 && (completion?.toDoubleOrNull() ?: -1.0) == 0.0
    }

    @Serializable
    private data class ErrorResponse(val error: ErrorBody? = null) {
        @Serializable
        data class ErrorBody(val message: String? = null)
    }
}
