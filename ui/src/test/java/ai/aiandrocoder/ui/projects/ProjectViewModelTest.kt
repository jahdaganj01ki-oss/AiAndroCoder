package ai.aiandrocoder.ui.projects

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
import ai.aiandrocoder.core.routing.AccountState
import ai.aiandrocoder.data.config.ConfigStore
import ai.aiandrocoder.data.projects.FileProjectStore
import ai.aiandrocoder.data.projects.ProjectStore
import ai.aiandrocoder.data.secrets.SecretStore
import ai.aiandrocoder.data.stats.AccountStatsStore
import ai.aiandrocoder.providers.RoutingLlmClient
import ai.aiandrocoder.ui.AppDependencies
import io.ktor.client.engine.mock.respond
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectViewModelTest {

    // The file-backed store does real IO on Dispatchers.IO, so these tests
    // run in real time and poll the state instead of using a test scheduler.
    private suspend fun awaitState(predicate: (ProjectUiState) -> Boolean): ProjectUiState =
        withTimeout(10_000) {
            while (!predicate(viewModel.state.value)) delay(25)
            viewModel.state.value
        }

    private class FakeConfigStore(initial: AppConfig) : ConfigStore {
        private val flow = MutableStateFlow(initial)
        override val config: Flow<AppConfig> = flow
        override suspend fun current(): AppConfig = flow.value
        override suspend fun save(config: AppConfig) { flow.value = config }
        override suspend fun update(transform: (AppConfig) -> AppConfig): AppConfig {
            flow.value = transform(flow.value)
            return flow.value
        }
    }

    private class FakeSecretStore : SecretStore {
        override suspend fun put(ref: String, secret: String) {}
        override suspend fun get(ref: String): String? = null
        override suspend fun remove(ref: String) {}
        override fun getCached(ref: String): String? = null
        override suspend fun loadCache() {}
    }

    private class FakeStatsStore : AccountStatsStore {
        override val states: Flow<Map<String, AccountState>> = MutableStateFlow(emptyMap())
        override suspend fun current(): Map<String, AccountState> = emptyMap()
        override suspend fun save(states: Map<String, AccountState>) {}
    }

    private class ScriptedClient(private val script: List<ChatResponse>) : LlmClient {
        private var index = 0
        override suspend fun chat(provider: ProviderConfig, account: AccountConfig, request: ChatRequest): LlmResult<ChatResponse> {
            val response = script.getOrElse(index) { script.last() }
            index++
            return LlmResult.Success(response)
        }

        override suspend fun listModels(provider: ProviderConfig, account: AccountConfig): LlmResult<List<ModelInfo>> =
            LlmResult.Success(
                listOf(
                    ModelInfo(id = "z-ai/glm-5.3:free", supportsTools = true, isFree = true),
                    ModelInfo(id = "paid/model", supportsTools = false, isFree = false)
                )
            )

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

    private lateinit var viewModel: ProjectViewModel
    private lateinit var store: FileProjectStore

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        store = FileProjectStore(Files.createTempDirectory("project-vm-test").toFile())
        val fakeClient = ScriptedClient(
            listOf(
                ChatResponse(
                    content = "",
                    model = "m1",
                    toolCalls = listOf(
                        ToolCall("c1", "write_file", """{"path":"Todo.kt","content":"// todo"}""")
                    ),
                    finishReason = "tool_calls"
                ),
                ChatResponse(content = "Fertig.", model = "m1")
            )
        )
        val deps = object : AppDependencies {
            override val configRepository: ConfigStore = FakeConfigStore(config())
            override val secretStore: SecretStore = FakeSecretStore()
            override val statsStore: AccountStatsStore = FakeStatsStore()
            override val llmClient: LlmClient = fakeClient
            override val routingClient: RoutingLlmClient = RoutingLlmClient(fakeClient, clock = { 1_000L }, sleeper = { })
            override val projectStore: ProjectStore = store
            override val githubApi: ai.aiandrocoder.github.GitHubApi = ai.aiandrocoder.github.GitHubApi(
                io.ktor.client.HttpClient(io.ktor.client.engine.mock.MockEngine {
                    respond("{}", io.ktor.http.HttpStatusCode.OK)
                }),
                tokenProvider = { null }
            )
            override val repoSync: ai.aiandrocoder.github.RepoSync = ai.aiandrocoder.github.RepoSync(githubApi)
        }
        viewModel = ProjectViewModel(deps)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `create project writes scaffold and selects it`() = runBlocking {
        viewModel.createProject("TodoTest")
        val state = awaitState { it.files.contains("settings.gradle.kts") }
        assertEquals("TodoTest", state.selected?.name)
        assertTrue(state.files.contains("app/src/main/java/app/todotest/MainActivity.kt"))
    }

    @Test
    fun `build run shows tool card and undo restores scaffold`() = runBlocking {
        viewModel.createProject("TodoTest")
        awaitState { it.files.contains("settings.gradle.kts") }
        viewModel.send("Baue eine To-do-App")
        var state = awaitState { !it.running && it.files.contains("Todo.kt") }
        assertTrue(state.items.any { it is SessionItem.ToolItem && it.name == "write_file" && !it.running })
        assertTrue(state.canUndo)

        viewModel.undo()
        state = awaitState { !it.files.contains("Todo.kt") && it.files.contains("settings.gradle.kts") }
        assertTrue(state.files.contains("settings.gradle.kts"))
    }

    @Test
    fun `model selection loads grouped models and persists choice`() = runBlocking {
        viewModel.createProject("TodoTest")
        awaitState { it.files.contains("settings.gradle.kts") }
        viewModel.loadModels()
        var state = awaitState { it.modelsByProvider["p1"]?.size == 2 }
        assertEquals("OpenRouter", state.providerNames["p1"])
        assertTrue(state.modelsByProvider["p1"]!!.first().isFree)

        viewModel.setModel("p1", "z-ai/glm-5.3:free")
        state = awaitState { it.selected?.modelId == "z-ai/glm-5.3:free" }
        assertEquals("p1", state.selected?.modelProviderId)

        viewModel.setModel(null, null)
        state = awaitState { it.selected?.modelId == null }
        assertEquals(null, state.selected?.modelProviderId)
    }
}
