package ai.aiandrocoder.agent

/**
 * The coding agent lives in this module: the tool-calling loop, file tools,
 * context selection, and the CI fix loop. Implemented from milestone M3 on.
 */
enum class AgentMode {
    PLAN,
    BUILD,
    FIX,
    REVIEW,
    ASK
}
