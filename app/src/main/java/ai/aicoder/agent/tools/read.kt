package ai.aicoder.agent.tools

import ai.aicoder.agent.ContextBudget
import ai.aicoder.core.ToolName
import kotlinx.serialization.json.JsonObject

/** Read a text file from the project folder (size-clamped). */
class ReadTool : AgentTool {
    override val name = ToolName.READ
    override val description = "Read a UTF-8 text file relative to the project root."
    override val parametersJson = """{"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}"""

    override suspend fun execute(args: JsonObject, ctx: ToolContext): String {
        val path = args.str("path")
        if (path.isBlank()) return "Missing 'path'."
        val content = ctx.project.read(path)
        return ContextBudget.clampFileContent(content, ctx.maxFileBytes)
    }
}