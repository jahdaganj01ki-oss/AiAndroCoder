package ai.aicoder.agent

import ai.aicoder.providers.ChatMessage
import ai.aicoder.providers.ChatRole

/**
 * Context window management: rough token estimation (~4 chars/token), auto
 * truncation that drops oldest messages first, and per-file size limiting.
 */
object ContextBudget {

    const val CHARS_PER_TOKEN = 4

    fun estimateTokens(text: String): Int = (text.length / CHARS_PER_TOKEN) + 1

    fun estimateTokens(messages: List<ChatMessage>): Int =
        messages.sumOf { estimateTokens(it.content) + estimateTokens(it.name ?: "") }

    /** Keep the system message plus the newest messages that fit [budget]. */
    fun truncate(messages: List<ChatMessage>, budget: Int): List<ChatMessage> {
        if (budget <= 0 || estimateTokens(messages) <= budget) return messages
        val system = messages.filter { it.role == ChatRole.SYSTEM }
        val rest = messages.filterNot { it.role == ChatRole.SYSTEM }
        val kept = ArrayList<ChatMessage>()
        var used = estimateTokens(system)
        for (msg in rest.asReversed()) {
            val cost = estimateTokens(msg.content) + estimateTokens(msg.name ?: "")
            if (used + cost > budget && kept.isNotEmpty()) break
            used += cost
            kept.add(0, msg)
        }
        return system + kept
    }

    /** Clamp a tool/file result to [maxBytes] UTF-8 bytes, appending a notice. */
    fun clampFileContent(content: String, maxBytes: Long): String {
        if (maxBytes <= 0 || content.toByteArray().size <= maxBytes) return content
        val truncated = String(content.toByteArray().copyOf(maxBytes.toInt()))
        return truncated + "\n…[truncated at ${maxBytes} bytes]"
    }
}