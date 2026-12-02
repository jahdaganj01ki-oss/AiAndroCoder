package ai.aicoder.providers

import kotlinx.coroutines.flow.Flow

/** Chat roles understood by the OpenAI-compatible wire format. */
enum class ChatRole { SYSTEM, USER, ASSISTANT, TOOL }

/** A single conversation message. */
data class ChatMessage(
    val role: ChatRole,
    val content: String = "",
    val toolCalls: List<ToolCall> = emptyList(),
    val toolCallId: String? = null,
    val name: String? = null,
)

/** A tool definition advertised to the model. */
data class ToolSpec(
    val name: String,
    val description: String,
    val parametersJson: String,
)

/** A model-emitted tool invocation. */
data class ToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String,
)

/** Normalized chat completion request. */
data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val tools: List<ToolSpec> = emptyList(),
    val temperature: Double = 0.2,
    val stream: Boolean = false,
)

/** Normalized chat completion result. */
data class ChatResponse(
    val content: String = "",
    val toolCalls: List<ToolCall> = emptyList(),
    val finishReason: String? = null,
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
)

/** Streaming events emitted by [ProviderAdapter.stream]. */
sealed interface StreamEvent {
    data class Delta(val text: String) : StreamEvent
    data class Done(val response: ChatResponse) : StreamEvent
    data class Error(val error: Throwable) : StreamEvent
}

/**
 * Abstraction over an OpenAI-compatible provider. Implementations only differ in
 * base URL / auth; the wire protocol is normalized in [OpenAICompatAdapter].
 */
interface ProviderAdapter {
    val id: String
    suspend fun chat(request: ChatRequest): ChatResponse
    fun stream(request: ChatRequest): Flow<StreamEvent>
    suspend fun listModels(): List<String>
}