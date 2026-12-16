package ai.aiandrocoder.core.routing

/** One logged provider attempt, shown later in the agent history. */
data class RequestLogEntry(
    val timestampMs: Long,
    val providerId: String,
    val accountId: String,
    val accountLabel: String,
    val modelId: String,
    val latencyMs: Long,
    val success: Boolean,
    val errorMessage: String? = null,
    val switchReason: String? = null
)

/** Bounded in-memory request protocol; newest entries last. */
class RequestLog(private val maxEntries: Int = DEFAULT_MAX_ENTRIES) {

    private val entries = ArrayDeque<RequestLogEntry>()

    fun record(entry: RequestLogEntry) {
        entries.addLast(entry)
        while (entries.size > maxEntries) entries.removeFirst()
    }

    fun all(): List<RequestLogEntry> = entries.toList()

    fun latest(count: Int): List<RequestLogEntry> = entries.takeLast(count)

    fun clear() = entries.clear()

    companion object {
        const val DEFAULT_MAX_ENTRIES: Int = 200
    }
}
