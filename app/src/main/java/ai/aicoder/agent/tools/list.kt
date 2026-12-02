package ai.aicoder.agent.tools

import ai.aicoder.core.ToolName
import kotlinx.serialization.json.JsonObject

/** List directory contents relative to the project root. */
class ListTool : AgentTool {
    override val name = ToolName.LIST
    override val description = "List files and directories at a path (default: project root)."
    override val parametersJson =
        """{"type":"object","properties":{"path":{"type":"string"}}}"""

    override suspend fun execute(args: JsonObject, ctx: ToolContext): String {
        val path = args.str("path")
        val nodes = ctx.project.list(path)
        if (nodes.isEmpty()) return "(empty)"
        return nodes.joinToString("\n") {
            val suffix = if (it.isDirectory) "/" else " (${it.sizeBytes} B)"
            it.name + suffix
        }
    }
}