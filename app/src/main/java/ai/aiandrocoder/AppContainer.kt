package ai.aiandrocoder

import android.content.Context
import ai.aiandrocoder.core.llm.ApiKeyProvider
import ai.aiandrocoder.data.config.ConfigRepository
import ai.aiandrocoder.data.projects.FileProjectStore
import ai.aiandrocoder.data.secrets.KeystoreSecretStore
import ai.aiandrocoder.data.stats.StatsStore
import java.io.File
import ai.aiandrocoder.providers.OpenAiCompatibleClient
import ai.aiandrocoder.providers.RoutingLlmClient
import ai.aiandrocoder.ui.AppDependencies
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout

/** Manual dependency wiring; grows with later milestones. */
class AppContainer(context: Context) : AppDependencies {

    override val configRepository = ConfigRepository(context)
    override val secretStore = KeystoreSecretStore(context)
    override val statsStore = StatsStore(context)
    override val projectStore = FileProjectStore(File(context.filesDir, "projects"))

    private val httpClient = HttpClient(OkHttp) {
        install(HttpTimeout) {
            requestTimeoutMillis = 120_000
            connectTimeoutMillis = 30_000
            socketTimeoutMillis = 120_000
        }
    }

    override val llmClient = OpenAiCompatibleClient(
        httpClient = httpClient,
        apiKeyProvider = ApiKeyProvider { account -> secretStore.getCached(account.apiKeyRef) }
    )

    override val routingClient = RoutingLlmClient(llmClient)

    override val githubApi = ai.aiandrocoder.github.GitHubApi(
        httpClient = httpClient,
        tokenProvider = { secretStore.getCached(ai.aiandrocoder.ui.GITHUB_TOKEN_REF) }
    )

    override val repoSync = ai.aiandrocoder.github.RepoSync(githubApi)
}
