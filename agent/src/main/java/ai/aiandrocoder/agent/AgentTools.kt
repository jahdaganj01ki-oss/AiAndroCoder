package ai.aiandrocoder.agent

import ai.aiandrocoder.core.llm.ToolCall
import ai.aiandrocoder.core.llm.ToolDefinition
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** How much the agent may do without asking; set per project. */
enum class AutonomyLevel {
    /** Every write needs approval. */
    CAUTIOUS,
    /** Writes allowed; build configuration needs approval. David's default. */
    BALANCED,
    /** Writes and build configuration allowed without approval. */
    AUTONOMOUS
}

/** An approval the UI must show before a tool runs. */
data class ApprovalRequest(
    val toolName: String,
    val path: String,
    val reason: String,
    val diffSummary: String
)

/** Outcome of one tool call, ready to go back to the model. */
data class ToolOutcome(
    val resultText: String,
    val isError: Boolean = false,
    val diffSummary: String? = null
)

/** Tool definitions offered to the model, gated by mode. */
object AgentTools {

    fun definitions(mode: AgentMode): List<ToolDefinition> {
        val readTools = listOf(listFiles(), readFile(), searchCode(), askUser())
        return when (mode) {
            AgentMode.BUILD, AgentMode.FIX -> readTools + listOf(writeFile(), editFile())
            AgentMode.PLAN, AgentMode.ASK, AgentMode.REVIEW -> readTools
        }
    }

    fun isWriteTool(name: String): Boolean = name == "write_file" || name == "edit_file"

    private fun schema(properties: JsonObjectBuilder.() -> Unit, required: List<String>) = buildJsonObject {
        put("type", "object")
        putJsonObject("properties", properties)
        putJsonArray("required") { required.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
    }

    private fun stringProp(description: String) = buildJsonObject {
        put("type", "string")
        put("description", description)
    }

    private fun listFiles() = ToolDefinition(
        name = "list_files",
        description = "Listet alle Dateien des Projekts mit relativem Pfad auf.",
        parameters = schema({}, emptyList())
    )

    private fun readFile() = ToolDefinition(
        name = "read_file",
        description = "Liest den Inhalt einer Projektdatei.",
        parameters = schema({ put("path", stringProp("Relativer Pfad, z. B. app/src/main/java/MainActivity.kt")) }, listOf("path"))
    )

    private fun writeFile() = ToolDefinition(
        name = "write_file",
        description = "Schreibt eine Datei komplett neu oder legt sie an. Immer den vollständigen Inhalt senden.",
        parameters = schema({
            put("path", stringProp("Relativer Pfad der Datei"))
            put("content", stringProp("Vollständiger neuer Dateiinhalt"))
        }, listOf("path", "content"))
    )

    private fun editFile() = ToolDefinition(
        name = "edit_file",
        description = "Ersetzt einen eindeutigen Textabschnitt in einer Datei durch neuen Text.",
        parameters = schema({
            put("path", stringProp("Relativer Pfad der Datei"))
            put("old_text", stringProp("Exakter vorhandener Text, muss genau einmal vorkommen"))
            put("new_text", stringProp("Neuer Text"))
        }, listOf("path", "old_text", "new_text"))
    )

    private fun searchCode() = ToolDefinition(
        name = "search_code",
        description = "Sucht einen Text in allen Projektdateien und liefert Treffer mit Zeilennummer.",
        parameters = schema({ put("query", stringProp("Suchbegriff")) }, listOf("query"))
    )

    private fun askUser() = ToolDefinition(
        name = "ask_user",
        description = "Stellt dem Nutzer eine Rückfrage und wartet auf seine Antwort. Nur bei echter Unklarheit nutzen.",
        parameters = schema({ put("question", stringProp("Die Frage an den Nutzer")) }, listOf("question"))
    )
}

/**
 * Executes tool calls inside the project sandbox. Write tools are gated by
 * mode and autonomy; a declined approval goes back to the model as feedback
 * instead of aborting the run.
 */
class ToolExecutor(
    private val files: ProjectFiles,
    private val mode: AgentMode,
    private val autonomy: AutonomyLevel,
    private val approve: suspend (ApprovalRequest) -> Boolean,
    private val askUser: suspend (String) -> String
) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun execute(call: ToolCall): ToolOutcome {
        val args = runCatching { json.parseToJsonElement(call.argumentsJson).jsonObject }
            .getOrElse { return ToolOutcome("Argumente konnten nicht gelesen werden: ${it.message}", isError = true) }
        fun arg(name: String): String? = args[name]?.jsonPrimitive?.content

        if (AgentTools.isWriteTool(call.name) && mode != AgentMode.BUILD && mode != AgentMode.FIX) {
            return ToolOutcome("Schreiben ist im Modus $mode nicht erlaubt. Beschreibe stattdessen, was du ändern würdest.", isError = true)
        }

        return when (call.name) {
            "list_files" -> ToolOutcome(
                files.listFiles().ifEmpty { listOf("(noch keine Dateien)") }.joinToString("\n")
            )
            "read_file" -> {
                val path = arg("path") ?: return missingArg("path")
                when (val r = files.read(path)) {
                    is FileResult.Ok -> ToolOutcome(r.value)
                    is FileResult.Error -> ToolOutcome(r.message, isError = true)
                }
            }
            "search_code" -> {
                val query = arg("query") ?: return missingArg("query")
                when (val r = files.search(query)) {
                    is FileResult.Ok -> ToolOutcome(
                        if (r.value.isEmpty()) "Keine Treffer für \"$query\"." else r.value.joinToString("\n")
                    )
                    is FileResult.Error -> ToolOutcome(r.message, isError = true)
                }
            }
            "write_file" -> {
                val path = arg("path") ?: return missingArg("path")
                val content = arg("content") ?: return missingArg("content")
                val oldText = (files.read(path) as? FileResult.Ok)?.value ?: ""
                val diff = LineDiff.diff(oldText, content)
                if (!confirmWrite(call.name, path, diff)) return declined(path)
                when (val r = files.write(path, content)) {
                    is FileResult.Ok -> ToolOutcome(r.value, diffSummary = LineDiff.summary(diff))
                    is FileResult.Error -> ToolOutcome(r.message, isError = true)
                }
            }
            "edit_file" -> {
                val path = arg("path") ?: return missingArg("path")
                val oldText = arg("old_text") ?: return missingArg("old_text")
                val newText = arg("new_text") ?: return missingArg("new_text")
                val current = (files.read(path) as? FileResult.Ok)?.value
                    ?: return ToolOutcome("Datei nicht gefunden: $path", isError = true)
                val diff = LineDiff.diff(current, current.replace(oldText, newText))
                if (!confirmWrite(call.name, path, diff)) return declined(path)
                when (val r = files.edit(path, oldText, newText)) {
                    is FileResult.Ok -> ToolOutcome(r.value, diffSummary = LineDiff.summary(diff))
                    is FileResult.Error -> ToolOutcome(r.message, isError = true)
                }
            }
            "ask_user" -> {
                val question = arg("question") ?: return missingArg("question")
                ToolOutcome("Antwort des Nutzers: ${askUser(question)}")
            }
            else -> ToolOutcome("Unbekanntes Tool: ${call.name}", isError = true)
        }
    }

    private fun missingArg(name: String) = ToolOutcome("Fehlendes Argument: $name", isError = true)

    private fun declined(path: String) = ToolOutcome(
        "Der Nutzer hat die Änderung an $path abgelehnt. Fahre ohne diese Änderung fort oder frage nach.",
        isError = true
    )

    private suspend fun confirmWrite(toolName: String, path: String, diff: List<DiffLine>): Boolean {
        val needsApproval = when (autonomy) {
            AutonomyLevel.CAUTIOUS -> true
            AutonomyLevel.BALANCED -> isBuildConfig(path)
            AutonomyLevel.AUTONOMOUS -> false
        }
        if (!needsApproval) return true
        return approve(
            ApprovalRequest(
                toolName = toolName,
                path = path,
                reason = if (autonomy == AutonomyLevel.CAUTIOUS) "Jede Änderung braucht deine Freigabe."
                else "Build-Konfiguration braucht deine Freigabe.",
                diffSummary = LineDiff.summary(diff)
            )
        )
    }

    companion object {
        fun isBuildConfig(path: String): Boolean {
            val name = path.substringAfterLast('/')
            return name.endsWith(".gradle.kts") ||
                name == "libs.versions.toml" ||
                name == "AndroidManifest.xml" ||
                name == "gradle.properties" ||
                name == "settings.gradle.kts"
        }
    }
}
