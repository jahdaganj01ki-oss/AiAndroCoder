package ai.aiandrocoder.agent

import ai.aiandrocoder.core.config.AppConfig
import ai.aiandrocoder.core.config.ModelAlias
import ai.aiandrocoder.core.llm.ChatMessage
import ai.aiandrocoder.core.llm.ChatRole
import ai.aiandrocoder.core.llm.LlmResult
import ai.aiandrocoder.core.llm.ToolCall
import ai.aiandrocoder.providers.RoutingLlmClient

/** Events the UI renders as chat bubbles and tool cards during a run. */
sealed class AgentEvent {
    data class AssistantText(val text: String, val servedBy: String?) : AgentEvent()
    data class ToolStarted(val call: ToolCall) : AgentEvent()
    data class ToolFinished(val call: ToolCall, val outcome: ToolOutcome) : AgentEvent()
    data class Finished(val reason: String) : AgentEvent()
    data class Failed(val message: String) : AgentEvent()
}

data class AgentRunResult(
    val messages: List<ChatMessage>,
    val completed: Boolean
)

/**
 * The agent loop: system prompt + history go to the routed model, tool
 * calls run in the project sandbox, results go back as tool messages.
 * A snapshot is taken before the first write so the run can be undone.
 */
class AgentLoop(
    private val routingClient: RoutingLlmClient,
    private val configProvider: () -> AppConfig,
    private val alias: ModelAlias = ModelAlias.CODER,
    private val maxIterations: Int = 25
) {

    suspend fun run(
        files: ProjectFiles,
        projectName: String,
        history: List<ChatMessage>,
        userText: String,
        mode: AgentMode,
        autonomy: AutonomyLevel,
        approve: suspend (ApprovalRequest) -> Boolean,
        askUser: suspend (String) -> String,
        onEvent: (AgentEvent) -> Unit,
        /** Direct provider/model choice of the project; null uses the alias. */
        modelOverride: Pair<String, String>? = null
    ): AgentRunResult {
        val snapshots = SnapshotManager(files)
        val executor = ToolExecutor(files, mode, autonomy, approve, askUser)
        val definitions = AgentTools.definitions(mode)

        val messages = mutableListOf<ChatMessage>()
        messages += ChatMessage(ChatRole.SYSTEM, AgentPrompts.systemPrompt(mode, projectName, files.listFiles()))
        messages += history.filter { it.role != ChatRole.SYSTEM }
        messages += ChatMessage(ChatRole.USER, userText)

        var snapshotTaken = false
        var iteration = 0
        while (iteration < maxIterations) {
            iteration++
            val result = if (modelOverride != null) {
                routingClient.chatToModel(
                    config = configProvider(),
                    providerId = modelOverride.first,
                    modelId = modelOverride.second,
                    messages = messages,
                    tools = definitions,
                    toolChoice = "auto"
                )
            } else {
                routingClient.chat(
                    config = configProvider(),
                    alias = alias,
                    messages = messages,
                    tools = definitions,
                    toolChoice = "auto"
                )
            }
            when (result) {
                is LlmResult.Failure -> {
                    onEvent(AgentEvent.Failed(result.error.message))
                    return AgentRunResult(messages.drop(1), completed = false)
                }
                is LlmResult.Success -> {
                    val response = result.value.response
                    val servedBy = "${result.value.providerId} · ${result.value.accountId}"
                    messages += ChatMessage(
                        role = ChatRole.ASSISTANT,
                        content = response.content,
                        toolCalls = response.toolCalls
                    )
                    if (response.content.isNotBlank()) {
                        onEvent(AgentEvent.AssistantText(response.content, servedBy))
                    }
                    if (!response.hasToolCalls) {
                        onEvent(AgentEvent.Finished("Fertig"))
                        return AgentRunResult(messages.drop(1), completed = true)
                    }
                    for (call in response.toolCalls) {
                        if (AgentTools.isWriteTool(call.name) && !snapshotTaken) {
                            snapshots.createSnapshot("Vor Agent-Lauf: ${userText.take(60)}")
                            snapshotTaken = true
                        }
                        onEvent(AgentEvent.ToolStarted(call))
                        val outcome = executor.execute(call)
                        onEvent(AgentEvent.ToolFinished(call, outcome))
                        messages += ChatMessage(
                            role = ChatRole.TOOL,
                            content = outcome.resultText,
                            toolCallId = call.id
                        )
                    }
                }
            }
        }
        onEvent(AgentEvent.Finished("Iterationslimit ($maxIterations) erreicht"))
        return AgentRunResult(messages.drop(1), completed = false)
    }
}
