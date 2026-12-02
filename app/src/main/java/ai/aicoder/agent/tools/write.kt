package ai.aicoder.agent.tools

import ai.aicoder.core.ToolName
import kotlinx.serialization.json.JsonObject

/** Write a UTF-8 text file (BUILD mode only). */
class WriteTool : AgentTool {
    override val name = ToolName.WRITE
    override val description = "Create or overwrite a text file relative to the project root."
    override val parametersJson =
        """{"type":"object","properties":{"path":{"type":"string"},"content":{"type":"string"}},"required":["path","content"]}"""

    override suspend fun execute(args: JsonObject, ctx: ToolContext): String {
        val path = args.str("path")
        val content = args.str("content")
        if (path.isBlank()) return "Missing 'path'."
        ctx.project.write(path, content)
        return "Wrote ${content.toByteArray().size} bytes to $path."
    }
}