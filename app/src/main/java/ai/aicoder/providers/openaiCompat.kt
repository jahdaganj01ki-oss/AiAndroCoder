package ai.aicoder.providers

import ai.aicoder.core.ErrorClassification
import ai.aicoder.core.ErrorKind
import ai.aicoder.core.ProviderException
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readLine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Generic OpenAI-compatible adapter. Handles /chat/completions (streaming and
 * non-streaming), tool-calling normalization and GET /models. Concrete providers
 * only override base URL / auth headers.
 */
open class OpenAICompatAdapter(
    override val id: String,
    private val baseUrl: String,
    private val apiKey: String,
    private val client: HttpClient,
    private val extraHeaders: Map<String, String> = emptyMap(),
) : ProviderAdapter {

    protected val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    private fun endpoint(path: String): String =
        baseUrl.trimEnd('/') + path

    private fun applyHeaders(builder: io.ktor.client.request.HttpRequestBuilder) {
        builder.header("Authorization", "Bearer $apiKey")
        extraHeaders.forEach { (k, v) -> builder.header(k, v) }
    }

    private fun buildBody(request: ChatRequest): JsonObject = buildJsonObject {
        put("model", request.model)
        put("stream", request.stream)
        put("temperature", request.temperature)
        put("messages", buildJsonArray {
            request.messages.forEach { msg ->
                add(buildJsonObject {
                    put("role", msg.role.name.lowercase())
                    if (msg.role == ChatRole.TOOL) {
                        put("tool_call_id", msg.toolCallId ?: "")
                        put("content", msg.content)
                    } else {
                        put("content", msg.content)
                        if (msg.toolCalls.isNotEmpty()) {
                            put("tool_calls", buildJsonArray {
                                msg.toolCalls.forEach { tc ->
                                    add(buildJsonObject {
                                        put("id", tc.id)
                                        put("type", "function")
                                        putJsonObject("function") {
                                            put("name", tc.name)
                                            put("arguments", tc.argumentsJson)
                                        }
                                    })
                                }
                            })
                        }
                    }
                })
            }
        })
        if (request.tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                request.tools.forEach { tool ->
                    add(buildJsonObject {
                        put("type", "function")
                        putJsonObject("function") {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("parameters", json.parseToJsonElement(tool.parametersJson))
                        }
                    })
                }
            })
        }
    }

    private fun classifyResponse(status: HttpStatusCode, body: String): ProviderException {
        val kind = ErrorClassification.fromHttpStatus(status.value)
        return ProviderException(kind, "HTTP ${status.value}: ${body.take(500)}", status.value)
    }

    override suspend fun chat(request: ChatRequest): ChatResponse {
        val response = client.post(endpoint("/chat/completions")) {
            applyHeaders(this)
            setBody(buildBody(request))
        }
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) throw classifyResponse(response.status, text)
        return parseCompletion(text)
    }

    private fun parseCompletion(text: String): ChatResponse {
        val root = json.parseToJsonElement(text).jsonObject
        val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject ?: return ChatResponse()
        val message = choice["message"]?.jsonObject ?: JsonObject(emptyMap())
        val content = message["content"]?.jsonPrimitive?.contentOrNull ?: ""
        val toolCalls = message["tool_calls"]?.jsonArray?.mapNotNull { el ->
            val obj = el.jsonObject
            val fn = obj["function"]?.jsonObject ?: return@mapNotNull null
            ToolCall(
                id = obj["id"]?.jsonPrimitive?.contentOrNull ?: "",
                name = fn["name"]?.jsonPrimitive?.contentOrNull ?: "",
                argumentsJson = fn["arguments"]?.jsonPrimitive?.contentOrNull ?: "{}",
            )
        } ?: emptyList()
        val usage = root["usage"]?.jsonObject
        return ChatResponse(
            content = content,
            toolCalls = toolCalls,
            finishReason = choice["finish_reason"]?.jsonPrimitive?.contentOrNull,
            promptTokens = usage?.get("prompt_tokens")?.jsonPrimitive?.int ?: 0,
            completionTokens = usage?.get("completion_tokens")?.jsonPrimitive?.int ?: 0,
        )
    }

    override fun stream(request: ChatRequest): Flow<StreamEvent> = flow {
        try {
            val response: HttpResponse = client.preparePost(endpoint("/chat/completions")) {
                applyHeaders(this)
                setBody(buildBody(request.copy(stream = true)))
            }.execute()
            if (!response.status.isSuccess()) {
                val err = response.bodyAsText()
                throw classifyResponse(response.status, err)
            }
            val channel: ByteReadChannel = response.body()
            val content = StringBuilder()
            var finish: String? = null
            var promptTokens = 0
            var completionTokens = 0
            val toolAcc = LinkedHashMap<Int, MutableToolCall>()
            while (true) {
                val line = channel.readLine() ?: break
                if (line.isBlank()) continue
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data == "[DONE]") break
                val obj = try {
                    json.parseToJsonElement(data).jsonObject
                } catch (t: Throwable) {
                    continue
                }
                obj["usage"]?.jsonObject?.let { u ->
                    promptTokens = u["prompt_tokens"]?.jsonPrimitive?.int ?: promptTokens
                    completionTokens = u["completion_tokens"]?.jsonPrimitive?.int ?: completionTokens
                }
                val choices = obj["choices"]?.jsonArray ?: continue
                for (ch in choices) {
                    val c = ch.jsonObject
                    c["finish_reason"]?.jsonPrimitive?.contentOrNull?.let { finish = it }
                    val delta = c["delta"]?.jsonObject ?: continue
                    delta["content"]?.jsonPrimitive?.contentOrNull?.let {
                        if (it.isNotEmpty()) {
                            content.append(it)
                            emit(StreamEvent.Delta(it))
                        }
                    }
                    delta["tool_calls"]?.jsonArray?.forEach { el ->
                        val tc = el.jsonObject
                        val index = tc["index"]?.jsonPrimitive?.int ?: 0
                        val acc = toolAcc.getOrPut(index) { MutableToolCall() }
                        tc["id"]?.jsonPrimitive?.contentOrNull?.let { acc.id = it }
                        val fn = tc["function"]?.jsonObject
                        fn?.get("name")?.jsonPrimitive?.contentOrNull?.let { acc.name = it }
                        fn?.get("arguments")?.jsonPrimitive?.contentOrNull?.let { acc.arguments.append(it) }
                    }
                }
            }
            val calls = toolAcc.values
                .filter { it.name != null }
                .map { ToolCall(it.id ?: "", it.name!!, it.arguments.ifEmpty { "{}" }) }
            emit(
                StreamEvent.Done(
                    ChatResponse(
                        content = content.toString(),
                        toolCalls = calls,
                        finishReason = finish,
                        promptTokens = promptTokens,
                        completionTokens = completionTokens,
                    ),
                ),
            )
        } catch (t: Throwable) {
            emit(StreamEvent.Error(t))
        }
    }

    override suspend fun listModels(): List<String> {
        val response = client.get(endpoint("/models")) { applyHeaders(this) }
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) throw classifyResponse(response.status, text)
        val root = json.parseToJsonElement(text).jsonObject
        return root["data"]?.jsonArray?.mapNotNull {
            it.jsonObject["id"]?.jsonPrimitive?.contentOrNull
        } ?: emptyList()
    }
}

private class MutableToolCall {
    var id: String? = null
    var name: String? = null
    val arguments = StringBuilder()
}