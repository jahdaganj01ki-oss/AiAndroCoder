package ai.aiandrocoder.ui.providers

import ai.aiandrocoder.core.config.AccountConfig
import ai.aiandrocoder.core.config.AppConfig
import ai.aiandrocoder.core.config.ModelAlias
import ai.aiandrocoder.core.config.ProviderConfig
import ai.aiandrocoder.core.config.ProviderKind
import ai.aiandrocoder.core.config.RoutingStrategy
import ai.aiandrocoder.core.llm.ChatRequest
import ai.aiandrocoder.core.llm.ChatResponse
import ai.aiandrocoder.core.llm.ConnectionTestResult
import ai.aiandrocoder.core.llm.LlmClient
import ai.aiandrocoder.core.llm.LlmResult
import ai.aiandrocoder.core.llm.ModelInfo
import ai.aiandrocoder.core.routing.AccountState
import ai.aiandrocoder.data.config.ConfigStore
import ai.aiandrocoder.data.projects.FileProjectStore
import ai.aiandrocoder.data.projects.ProjectStore
import ai.aiandrocoder.data.secrets.SecretStore
import java.nio.file.Files
import ai.aiandrocoder.data.stats.AccountStatsStore
import ai.aiandrocoder.providers.RoutingLlmClient
import ai.aiandrocoder.ui.AppDependencies
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProvidersViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private class FakeConfigStore : ConfigStore {
        private val flow = MutableStateFlow(AppConfig())
        override val config: Flow<AppConfig> = flow
        override suspend fun current(): AppConfig = flow.value
        override suspend fun save(config: AppConfig) { flow.value = config }
        override suspend fun update(transform: (AppConfig) -> AppConfig): AppConfig {
            flow.value = transform(flow.value)
            return flow.value
        }
    }

    private class FakeSecretStore : SecretStore {
        val secrets = mutableMapOf<String, String>()
        override suspend fun put(ref: String, secret: String) { secrets[ref] = secret }
        override suspend fun get(ref: String): String? = secrets[ref]
        override suspend fun remove(ref: String) { secrets.remove(ref) }
        override fun getCached(ref: String): String? = secrets[ref]
        override suspend fun loadCache() = Unit
    }

    private class FakeStatsStore : AccountStatsStore {
        private val flow = MutableStateFlow<Map<String, AccountState>>(emptyMap())
        override val states: Flow<Map<String, AccountState>> = flow
        override suspend fun current(): Map<String, AccountState> = flow.value
        override suspend fun save(states: Map<String, AccountState>) { flow.value = states }
    }

    private class FakeLlmClient : LlmClient {
        override suspend fun chat(
            provider: ProviderConfig,
            account: AccountConfig,
            request: ChatRequest
        ): LlmResult<ChatResponse> = LlmResult.Success(ChatResponse("Antwort", request.model))

        override suspend fun listModels(
            provider: ProviderConfig,
            account: AccountConfig
        ): LlmResult<List<ModelInfo>> = LlmResult.Success(
            listOf(ModelInfo("free-model:free", isFree = true), ModelInfo("paid-model"))
        )

        override suspend fun testConnection(
            provider: ProviderConfig,
            account: AccountConfig
        ): ConnectionTestResult = ConnectionTestResult(success = true, latencyMs = 42, modelCount = 2)
    }

    private lateinit var configStore: FakeConfigStore
    private lateinit var secretStore: FakeSecretStore
    private lateinit var viewModel: ProvidersViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        configStore = FakeConfigStore()
        secretStore = FakeSecretStore()
        val fakeClient = FakeLlmClient()
        val deps = object : AppDependencies {
            override val configRepository: ConfigStore = configStore
            override val secretStore: SecretStore = this@ProvidersViewModelTest.secretStore
            override val statsStore: AccountStatsStore = FakeStatsStore()
            override val llmClient: LlmClient = fakeClient
            override val routingClient: RoutingLlmClient = RoutingLlmClient(fakeClient, clock = { 1_000L }, sleeper = { })
            override val projectStore: ProjectStore = FileProjectStore(Files.createTempDirectory("vm-test").toFile())
            override val githubApi: ai.aiandrocoder.github.GitHubApi = ai.aiandrocoder.github.GitHubApi(
                io.ktor.client.HttpClient(io.ktor.client.engine.mock.MockEngine {
                    respond("{}", io.ktor.http.HttpStatusCode.OK)
                }),
                tokenProvider = { null }
            )
            override val repoSync: ai.aiandrocoder.github.RepoSync = ai.aiandrocoder.github.RepoSync(githubApi)
        }
        viewModel = ProvidersViewModel(deps)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `onboarding is needed until first account exists`() = runTest(dispatcher) {
        advanceUntilIdle()
        assertTrue(viewModel.state.value.onboardingNeeded)
        viewModel.addProvider(ProviderKind.OPENROUTER, null)
        advanceUntilIdle()
        val providerId = viewModel.state.value.config.providers.first().id
        viewModel.addAccount(providerId, "Haupt", "test-key-123")
        advanceUntilIdle()
        assertFalse(viewModel.state.value.onboardingNeeded)
    }

    @Test
    fun `adding an account stores the key only in the secret store`() = runTest(dispatcher) {
        viewModel.addProvider(ProviderKind.OPENROUTER, null)
        advanceUntilIdle()
        val providerId = viewModel.state.value.config.providers.first().id
        viewModel.addAccount(providerId, "Haupt", "test-key-123")
        advanceUntilIdle()
        val account = viewModel.state.value.config.providers.first().accounts.first()
        assertEquals("test-key-123", secretStore.secrets[account.apiKeyRef])
        assertFalse(account.apiKeyRef.contains("test-key-123"))
        assertEquals("••••-123", viewModel.maskedKey(account))
    }

    @Test
    fun `two accounts of one provider can be added and tested`() = runTest(dispatcher) {
        viewModel.addProvider(ProviderKind.NVIDIA_NIM, null)
        advanceUntilIdle()
        val provider = viewModel.state.value.config.providers.first()
        viewModel.addAccount(provider.id, "Eins", "test-key-1")
        viewModel.addAccount(provider.id, "Zwei", "test-key-2")
        advanceUntilIdle()
        val accounts = viewModel.state.value.config.providers.first().accounts
        assertEquals(2, accounts.size)
        accounts.forEach { viewModel.testConnection(provider, it) }
        advanceUntilIdle()
        accounts.forEach { account ->
            val result = viewModel.state.value.testResults[account.id]
            assertTrue(result?.success == true)
            assertEquals(2, result?.modelCount)
        }
    }

    @Test
    fun `assigning an alias and sending a test chat works end to end`() = runTest(dispatcher) {
        viewModel.addProvider(ProviderKind.OPENROUTER, null)
        advanceUntilIdle()
        val provider = viewModel.state.value.config.providers.first()
        viewModel.addAccount(provider.id, "Haupt", "test-key-123")
        advanceUntilIdle()
        viewModel.assignAlias(ModelAlias.DEFAULT, provider.id, "free-model:free")
        advanceUntilIdle()
        viewModel.sendTestChat(ModelAlias.DEFAULT, "Hallo?")
        advanceUntilIdle()
        val exchange = viewModel.state.value.chatHistory.last()
        assertEquals("Antwort", exchange.answer)
        assertTrue(exchange.servedBy!!.contains("OpenRouter"))
        assertEquals(1, viewModel.state.value.requestLog.size)
    }

    @Test
    fun `strategy changes are persisted`() = runTest(dispatcher) {
        viewModel.setGlobalStrategy(RoutingStrategy.ROUND_ROBIN)
        advanceUntilIdle()
        assertEquals(RoutingStrategy.ROUND_ROBIN, configStore.current().routing.globalStrategy)
    }
}
