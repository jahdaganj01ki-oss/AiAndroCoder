package ai.aiandrocoder.agent

enum class DiffKind { CONTEXT, ADDED, REMOVED }

data class DiffLine(val kind: DiffKind, val text: String)

/**
 * Small LCS-based line diff for the file view and approval cards.
 * Inputs are capped so a huge file cannot blow up the DP table.
 */
object LineDiff {

    private const val MAX_LINES = 1_500

    fun diff(oldText: String, newText: String): List<DiffLine> {
        val oldLines = oldText.lines().take(MAX_LINES)
        val newLines = newText.lines().take(MAX_LINES)
        val n = oldLines.size
        val m = newLines.size
        // LCS lengths table.
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (oldLines[i] == newLines[j]) dp[i + 1][j + 1] + 1
                else maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }
        val result = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                oldLines[i] == newLines[j] -> {
                    result += DiffLine(DiffKind.CONTEXT, oldLines[i]); i++; j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    result += DiffLine(DiffKind.REMOVED, oldLines[i]); i++
                }
                else -> {
                    result += DiffLine(DiffKind.ADDED, newLines[j]); j++
                }
            }
        }
        while (i < n) { result += DiffLine(DiffKind.REMOVED, oldLines[i]); i++ }
        while (j < m) { result += DiffLine(DiffKind.ADDED, newLines[j]); j++ }
        return result
    }

    fun summary(diff: List<DiffLine>): String {
        val added = diff.count { it.kind == DiffKind.ADDED }
        val removed = diff.count { it.kind == DiffKind.REMOVED }
        return "+$added / -$removed Zeilen"
    }
}
