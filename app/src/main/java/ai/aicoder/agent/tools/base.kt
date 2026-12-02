package ai.aicoder.agent.tools

import ai.aicoder.agent.ContextBudget
import ai.aicoder.core.AgentMode
import ai.aicoder.core.ModeGating
import ai.aicoder.core.ToolName
import ai.aicoder.data.ProjectStore
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Shared context passed to every tool execution. */
data class ToolContext(
    val project: ProjectStore,
    val maxFileBytes: Long,
    val mode: AgentMode,
)

/** A single agent tool. */
interface AgentTool {
    val name: ToolName
    val description: String
    val parametersJson: String
    suspend fun execute(args: JsonObject, ctx: ToolContext): String
}

/** Registry that advertises tools (per mode) and dispatches executions with gating. */
class ToolRegistry(private val tools: List<AgentTool>) {

    private val byName = tools.associateBy { it.name }

    fun specsFor(mode: AgentMode) = tools
        .filter { ModeGating.isAllowed(mode, it.name) }
        .map { ai.aicoder.providers.ToolSpec(it.name.name.lowercase(), it.description, it.parametersJson) }

    suspend fun execute(name: ToolName, args: JsonObject, ctx: ToolContext): String {
        val tool = byName[name] ?: return "Unknown tool: $name"
        if (!ModeGating.isAllowed(ctx.mode, name)) {
            return "Tool '$name' is disabled in ${ctx.mode} mode."
        }
        return try {
            tool.execute(args, ctx)
        } catch (t: Throwable) {
            "Tool '$name' failed: ${t.message}"
        }
    }

    companion object {
        fun create(project: ProjectStore, maxFileBytes: Long, mode: AgentMode): ToolRegistry {
            val ctxMode = mode
            val tools = listOf(
                ReadTool(),
                WriteTool(),
                EditTool(),
                ListTool(),
            )
            return ToolRegistry(tools)
        }
    }
}

internal fun JsonObject.str(key: String): String =
    this[key]?.jsonPrimitive?.content ?: ""