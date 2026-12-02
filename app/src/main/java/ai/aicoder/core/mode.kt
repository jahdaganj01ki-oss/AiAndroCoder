package ai.aicoder.core

/** Tool identifiers used by the agent loop and mode gating. */
enum class ToolName {
    READ,
    WRITE,
    EDIT,
    LIST,
}

/**
 * Central tool-gating rules. In PLAN mode the mutating tools (WRITE/EDIT) are
 * technically disabled; BUILD mode enables them. This is the single source of
 * truth enforced by the agent loop before any tool executes.
 */
object ModeGating {

    private val PLAN_ALLOWED: Set<ToolName> = setOf(ToolName.READ, ToolName.LIST)
    private val BUILD_ALLOWED: Set<ToolName> = ToolName.entries.toSet()

    fun allowedTools(mode: AgentMode): Set<ToolName> = when (mode) {
        AgentMode.PLAN -> PLAN_ALLOWED
        AgentMode.BUILD -> BUILD_ALLOWED
    }

    fun isAllowed(mode: AgentMode, tool: ToolName): Boolean = tool in allowedTools(mode)

    fun isMutating(tool: ToolName): Boolean = tool == ToolName.WRITE || tool == ToolName.EDIT
}