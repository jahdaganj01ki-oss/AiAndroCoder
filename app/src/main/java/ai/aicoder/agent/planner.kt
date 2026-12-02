package ai.aicoder.agent

import ai.aicoder.core.StepStatus
import java.util.UUID

/**
 * Turns model output (or a prompt) into a structured [PlanRecord]. Understands a
 * light markdown format: a title line, then numbered/bulleted steps, optional
 * "Dateien:" and "Risiken:" lines.
 */
object Planner {

    fun fromModelOutput(sessionId: String, raw: String, prompt: String): PlanRecord {
        val planId = UUID.randomUUID().toString()
        val lines = raw.lines()
        var title = "Plan"
        val steps = ArrayList<PlanStep>()
        var files: List<String> = emptyList()
        var risks: List<String> = emptyList()

        for (line in lines) {
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> Unit
                trimmed.startsWith("# ") && title == "Plan" ->
                    title = trimmed.removePrefix("# ").trim()

                trimmed.startsWith("Dateien:", true) ->
                    files = parseList(trimmed.removePrefix("Dateien:").trim())

                trimmed.startsWith("Risiken:", true) ->
                    risks = parseList(trimmed.removePrefix("Risiken:").trim())

                Regex("""^(\d+[\.\)]|[-*])\s+""").containsMatchIn(trimmed) -> {
                    val text = Regex("""^(\d+[\.\)]|[-*])\s+""").replace(trimmed, "")
                    steps.add(
                        PlanStep(
                            id = UUID.randomUUID().toString(),
                            title = text,
                            status = StepStatus.OPEN,
                            orderIndex = steps.size,
                        ),
                    )
                }
            }
        }

        if (steps.isEmpty()) {
            steps.add(
                PlanStep(
                    id = UUID.randomUUID().toString(),
                    title = prompt.take(120).ifBlank { "Aufgabe ausführen" },
                    status = StepStatus.OPEN,
                    orderIndex = 0,
                ),
            )
        }
        return PlanRecord(planId, sessionId, title, steps, risks)
    }

    fun fallback(sessionId: String, prompt: String): PlanRecord = PlanRecord(
        id = UUID.randomUUID().toString(),
        sessionId = sessionId,
        title = "Plan",
        steps = listOf(
            PlanStep(
                id = UUID.randomUUID().toString(),
                title = prompt.take(120).ifBlank { "Aufgabe ausführen" },
                status = StepStatus.OPEN,
                orderIndex = 0,
            ),
        ),
    )

    private fun parseList(text: String): List<String> =
        text.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
}