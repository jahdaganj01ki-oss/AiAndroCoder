package ai.aicoder.agent

import ai.aicoder.agent.tools.ToolContext
import ai.aicoder.agent.tools.ToolRegistry
import ai.aicoder.core.AgentConfig
import ai.aicoder.core.AgentMode
import ai.aicoder.core.AppLog
import ai.aicoder.core.RouteTarget
import ai.aicoder.core.Router
import ai.aicoder.core.ToolName
import ai.aicoder.data.ProjectStore
import ai.aicoder.providers.ChatMessage
import ai.aicoder.providers.ChatRequest
import ai.aicoder.providers.ChatResponse
import ai.aicoder.providers.ChatRole
import ai.aicoder.providers.StreamEvent
import ai.aicoder.providers.ToolCall
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

/** Callbacks the loop uses to stream output and persist state. */
interface AgentLoopListener {
    fun onDelta(text: String) {}
    fun onAssistantMessage(content: String, toolCalls: List<ToolCall>) {}
    fun onToolResult(name: ToolName, result: String) {}
    fun onPlan(plan: PlanRecord) {}
}

data class LoopRequest(
    val sessionId: String,
    val prompt: String,
    val mode: AgentMode,
    val model: String,
    val targets: List<RouteTarget>,
    val agentConfig: AgentConfig,
    val systemPrompt: String,
)

data class AgentResult(
    val text: String,
    val plan: PlanRecord?,
    val iterations: Int,
    val timedOut: Boolean = false,
    val cancelled: Boolean = false,
)

/**
 * The agent tool-calling loop. Enforces max-iterations, a hard timeout and
 * cooperative cancellation (graceful stop), performs one tool-parse repair, and
 * produces a [PlanRecord] in PLAN mode. Mutating tools are gated by mode.
 */
class AgentLoop(
    private val router: Router,
    private val project: ProjectStore,
) {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    suspend fun run(request: LoopRequest, listener: AgentLoopListener = object : AgentLoopListener() {}): AgentResult {
        val registry = ToolRegistry.create(project, request.agentConfig.maxFileBytes, request.mode)
        val toolCtx = ToolContext(project, request.agentConfig.maxFileBytes, request.mode)
        val messages = mutableListOf(
            ChatMessage(ChatRole.SYSTEM, request.systemPrompt),
            ChatMessage(ChatRole.USER, request.prompt),
        )
        var iterations = 0
        var repairUsed = false
        var finalText = ""
        var plan: PlanRecord? = null
        var timedOut = false

        try {
            withTimeout(request.agentConfig.hardTimeoutSeconds * 1000L) {
                while (iterations < request.agentConfig.maxIterations) {
                    iterations++
                    val chatReq = ChatRequest(
                        model = request.model,
                        messages = messages.toList(),
                        tools = registry.specsFor(request.mode),
                        stream = true,
                    )
                    val response = collectResponse(request, chatReq, listener)
                    if (response.toolCalls.isEmpty()) {
                        finalText = response.content
                        if (request.mode == AgentMode.PLAN) {
                            plan = Planner.fromModelOutput(request.sessionId, response.content, request.prompt)
                            listener.onPlan(plan!!)
                        }
                        break
                    }
                    messages.add(
                        ChatMessage(
                            role = ChatRole.ASSISTANT,
                            content = response.content,
                            toolCalls = response.toolCalls,
                        ),
                    )
                    listener.onAssistantMessage(response.content, response.toolCalls)
                    for (tc in response.toolCalls) {
                        val name = runCatching { ToolName.valueOf(tc.name.uppercase()) }.getOrNull()
                        if (name == null) {
                            messages.add(toolMessage(tc.id, "Unknown tool: ${tc.name}"))
                            continue
                        }
                        val argsObj = parseArgs(tc.argumentsJson)
                        if (argsObj == null) {
                            if (!repairUsed) {
                                repairUsed = true
                                messages.add(toolMessage(tc.id, "Invalid JSON arguments. Re-send valid JSON."))
                                continue
                            }
                            messages.add(toolMessage(tc.id, "Invalid JSON arguments after repair attempt."))
                            continue
                        }
                        val result = registry.execute(name, argsObj, toolCtx)
                        listener.onToolResult(name, result)
                        messages.add(toolMessage(tc.id, result))
                    }
                }
            }
        } catch (t: TimeoutCancellationException) {
            timedOut = true
            AppLog.w("Agent loop hard timeout reached")
        } catch (c: CancellationException) {
            AppLog.i("Agent loop cancelled (graceful stop)")
            return AgentResult(finalText, plan, iterations, cancelled = true)
        }
        return AgentResult(finalText, plan, iterations, timedOut = timedOut)
    }

    private suspend fun collectResponse(
        request: LoopRequest,
        chatReq: ChatRequest,
        listener: AgentLoopListener,
    ): ChatResponse {
        var content = StringBuilder()
        var toolCalls: List<ToolCall> = emptyList()
        var finish: String? = null
        var promptTokens = 0
        var completionTokens = 0
        router.stream(chatReq, request.targets).collect { event ->
            when (event) {
                is StreamEvent.Delta -> {
                    content.append(event.text)
                    listener.onDelta(event.text)
                }

                is StreamEvent.Done -> {
                    toolCalls = event.response.toolCalls
                    finish = event.response.finishReason
                    promptTokens = event.response.promptTokens
                    completionTokens = event.response.completionTokens
                }

                is StreamEvent.Error -> throw event.error
            }
        }
        return ChatResponse(
            content = content.toString(),
            toolCalls = toolCalls,
            finishReason = finish,
            promptTokens = promptTokens,
            completionTokens = completionTokens,
        )
    }

    private fun parseArgs(raw: String): JsonObject? = try {
        json.parseToJsonElement(raw).jsonObject
    } catch (t: Throwable) {
        null
    }

    private fun toolMessage(id: String, content: String) =
        ChatMessage(ChatRole.TOOL, content, toolCallId = id)

    companion object {
        /** Build the system prompt, embedding AGENTS.md from the project root if present. */
        fun buildSystemPrompt(project: ProjectStore, mode: AgentMode): String {
            val base = buildString {
                appendLine("You are AiAndroCoder, an autonomous coding agent working inside a user-selected project folder.")
                appendLine("You can read, list, write and edit files via tools. No shell access is available.")
                appendLine("Current mode: ${mode.name}. " + if (mode == AgentMode.PLAN) {
                    "Produce a structured plan only; do not modify files."
                } else {
                    "Execute the plan and modify files as needed."
                })
            }
            val agents = readAgentsMd(project)
            return if (agents.isNullOrBlank()) base else base + "\n\nProject instructions (AGENTS.md):\n" + agents
        }

        private fun readAgentsMd(project: ProjectStore): String? = try {
            if (!project.exists("AGENTS.md")) return null
            val content = project.read("AGENTS.md")
            if (Regex("(?i)(api[-_]?key|secret|password)\\s*[:=]").containsMatchIn(content)) {
                AppLog.w("AGENTS.md contains a possible secret; ignoring file")
                null
            } else {
                content
            }
        } catch (t: Throwable) {
            null
        }
    }
}