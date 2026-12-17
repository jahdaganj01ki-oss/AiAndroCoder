package ai.aiandrocoder.agent

import ai.aiandrocoder.core.config.AccountConfig
import ai.aiandrocoder.core.config.AliasTarget
import ai.aiandrocoder.core.config.AppConfig
import ai.aiandrocoder.core.config.ModelAlias
import ai.aiandrocoder.core.config.ProviderConfig
import ai.aiandrocoder.core.config.ProviderKind
import ai.aiandrocoder.core.llm.ChatRequest
import ai.aiandrocoder.core.llm.ChatResponse
import ai.aiandrocoder.core.llm.ConnectionTestResult
import ai.aiandrocoder.core.llm.LlmClient
import ai.aiandrocoder.core.llm.LlmResult
import ai.aiandrocoder.core.llm.ModelInfo
import ai.aiandrocoder.core.llm.ToolCall
import ai.aiandrocoder.providers.RoutingLlmClient
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentLoopTest {

    /** Scripted fake: first answer writes a file via tool, second finishes. */
    private class ScriptedClient(private val script: List<ChatResponse>) : LlmClient {
        private var index = 0
        override suspend fun chat(provider: ProviderConfig, account: AccountConfig, request: ChatRequest): LlmResult<ChatResponse> {
            val response = script.getOrElse(index) { script.last() }
            index++
            return LlmResult.Success(response)
        }

        override suspend fun listModels(provider: ProviderConfig, account: AccountConfig): LlmResult<List<ModelInfo>> =
            LlmResult.Success(emptyList())

        override suspend fun testConnection(provider: ProviderConfig, account: AccountConfig): ConnectionTestResult =
            ConnectionTestResult(success = true, latencyMs = 1)
    }

    private fun config(): AppConfig {
        val provider = ProviderConfig(
            id = "p1", kind = ProviderKind.OPENROUTER, displayName = "OpenRouter",
            baseUrl = "https://openrouter.ai/api/v1",
            accounts = listOf(AccountConfig(id = "a1", label = "Main", apiKeyRef = "ref"))
        )
        return AppConfig(
            providers = listOf(provider),
            aliases = mapOf(ModelAlias.CODER to AliasTarget(providerId = "p1", modelId = "m1"))
        )
    }

    private fun loopWith(script: List<ChatResponse>, maxIterations: Int = 25): AgentLoop =
        AgentLoop(RoutingLlmClient(ScriptedClient(script)), { config() }, maxIterations = maxIterations)

    @Test
    fun `build run writes file from tool call and finishes`() = runTest {
        val dir = Files.createTempDirectory("agentloop-test").toFile()
        val files = ProjectFiles(dir)
        val script = listOf(
            ChatResponse(
                content = "",
                model = "m1",
                toolCalls = listOf(
                    ToolCall("c1", "write_file", """{"path":"app/Main.kt","content":"fun main() {}"}""")
                ),
                finishReason = "tool_calls"
            ),
            ChatResponse(content = "Fertig gebaut.", model = "m1")
        )
        val events = mutableListOf<AgentEvent>()
        val result = loopWith(script).run(
            files = files,
            projectName = "Test",
            history = emptyList(),
            userText = "Baue eine App",
            mode = AgentMode.BUILD,
            autonomy = AutonomyLevel.BALANCED,
            approve = { true },
            askUser = { "" },
            onEvent = { events += it }
        )
        assertTrue(result.completed)
        assertEquals("fun main() {}", (files.read("app/Main.kt") as FileResult.Ok).value)
        assertTrue(events.any { it is AgentEvent.ToolFinished })
        assertTrue(events.any { it is AgentEvent.Finished })
        // A snapshot was taken before the write, so undo is possible.
        assertTrue(SnapshotManager(files).latestSnapshot() != null)
    }

    @Test
    fun `plan mode never writes`() = runTest {
        val dir = Files.createTempDirectory("agentloop-plan").toFile()
        val files = ProjectFiles(dir)
        val script = listOf(
            ChatResponse(
                content = "",
                model = "m1",
                toolCalls = listOf(
                    ToolCall("c1", "write_file", """{"path":"x.txt","content":"nope"}""")
                ),
                finishReason = "tool_calls"
            ),
            ChatResponse(content = "Hier ist der Plan.", model = "m1")
        )
        val result = loopWith(script).run(
            files = files,
            projectName = "Test",
            history = emptyList(),
            userText = "Plane eine App",
            mode = AgentMode.PLAN,
            autonomy = AutonomyLevel.BALANCED,
            approve = { true },
            askUser = { "" },
            onEvent = {}
        )
        assertTrue(result.completed)
        assertTrue(files.listFiles().isEmpty())
    }

    @Test
    fun `iteration limit stops endless tool loops`() = runTest {
        val dir = Files.createTempDirectory("agentloop-limit").toFile()
        val files = ProjectFiles(dir)
        val script = listOf(
            ChatResponse(
                content = "",
                model = "m1",
                toolCalls = listOf(ToolCall("c1", "list_files", "{}")),
                finishReason = "tool_calls"
            )
        )
        val result = loopWith(script, maxIterations = 3).run(
            files = files,
            projectName = "Test",
            history = emptyList(),
            userText = "Endlos",
            mode = AgentMode.BUILD,
            autonomy = AutonomyLevel.BALANCED,
            approve = { true },
            askUser = { "" },
            onEvent = {}
        )
        assertFalse(result.completed)
    }

    @Test
    fun `build config write needs approval in balanced autonomy`() = runTest {
        val dir = Files.createTempDirectory("executor-test").toFile()
        val files = ProjectFiles(dir)
        var approvals = 0
        val executor = ToolExecutor(
            files = files,
            mode = AgentMode.BUILD,
            autonomy = AutonomyLevel.BALANCED,
            approve = { approvals++; false },
            askUser = { "" }
        )
        val outcome = executor.execute(
            ToolCall("c1", "write_file", """{"path":"app/build.gradle.kts","content":"plugins {}"}""")
        )
        assertEquals(1, approvals)
        assertTrue(outcome.isError)
        assertTrue(files.listFiles().isEmpty())
    }
}
