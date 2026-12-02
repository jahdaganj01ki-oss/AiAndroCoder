package ai.aicoder.agent.tools

import ai.aicoder.core.ToolName
import kotlinx.serialization.json.JsonObject

/** Patch edit: replace the first occurrence of oldText with newText (BUILD only). */
class EditTool : AgentTool {
    override val name = ToolName.EDIT
    override val description =
        "Replace the first occurrence of 'oldText' with 'newText' in a file."
    override val parametersJson =
        """{"type":"object","properties":{"path":{"type":"string"},"oldText":{"type":"string"},"newText":{"type":"string"}},"required":["path","oldText","newText"]}"""

    override suspend fun execute(args: JsonObject, ctx: ToolContext): String {
        val path = args.str("path")
        val oldText = args.str("oldText")
        val newText = args.str("newText")
        if (path.isBlank()) return "Missing 'path'."
        if (oldText.isEmpty()) return "'oldText' must not be empty."
        ctx.project.edit(path, oldText, newText)
        return "Patched $path."
    }
}