package ai.aiandrocoder.core.llm

import ai.aiandrocoder.core.config.AccountConfig
import ai.aiandrocoder.core.config.ProviderConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ChatRole {
    @SerialName("system") SYSTEM,
    @SerialName("user") USER,
    @SerialName("assistant") ASSISTANT,
    @SerialName("tool") TOOL
}

@Serializable
data class ChatMessage(
    val role: ChatRole,
    val content: String
)

@Serializable
data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double? = null,
    @SerialName("max_tokens") val maxTokens: Int? = null
)

@Serializable
data class TokenUsage(
    @SerialName("prompt_tokens") val promptTokens: Int? = null,
    @SerialName("completion_tokens") val completionTokens: Int? = null,
    @SerialName("total_tokens") val totalTokens: Int? = null
)

data class ChatResponse(
    val content: String,
    val model: String,
    val usage: TokenUsage? = null
)

data class ModelInfo(
    val id: String,
    val contextLength: Int? = null,
    val supportsTools: Boolean? = null,
    val isFree: Boolean = false
)

data class ConnectionTestResult(
    val success: Boolean,
    val latencyMs: Long,
    val modelCount: Int = 0,
    val error: ProviderError? = null
)

/** Errors a provider call can end with. [isFailoverWorthy] drives account switching. */
sealed class ProviderError {
    abstract val message: String
    abstract val isFailoverWorthy: Boolean

    data class HttpError(
        val status: Int,
        override val message: String,
        val retryAfterMs: Long? = null
    ) : ProviderError() {
        override val isFailoverWorthy: Boolean
            get() = status == 401 || status == 403 || status == 429 || status >= 500
        val isRateLimit: Boolean get() = status == 429
    }

    data class Timeout(override val message: String = "Request timed out") : ProviderError() {
        override val isFailoverWorthy: Boolean = true
    }

    data class EmptyResponse(override val message: String = "Provider returned an empty response") : ProviderError() {
        override val isFailoverWorthy: Boolean = true
    }

    data class NetworkError(override val message: String) : ProviderError() {
        override val isFailoverWorthy: Boolean = true
    }

    data class Unknown(override val message: String) : ProviderError() {
        override val isFailoverWorthy: Boolean = false
    }
}

/** Result of one provider call: either a value or a classified [ProviderError]. */
sealed class LlmResult<out T> {
    data class Success<T>(val value: T) : LlmResult<T>()
    data class Failure(val error: ProviderError) : LlmResult<Nothing>()
}

/** Resolves the raw API key for an account from the encrypted secret store. */
fun interface ApiKeyProvider {
    fun apiKeyFor(account: AccountConfig): String?
}

/**
 * One OpenAI-compatible provider endpoint. Implementations must not log API
 * keys and must classify failures into [ProviderError] instead of throwing.
 */
interface LlmClient {
    suspend fun chat(provider: ProviderConfig, account: AccountConfig, request: ChatRequest): LlmResult<ChatResponse>
    suspend fun listModels(provider: ProviderConfig, account: AccountConfig): LlmResult<List<ModelInfo>>
    suspend fun testConnection(provider: ProviderConfig, account: AccountConfig): ConnectionTestResult
}
