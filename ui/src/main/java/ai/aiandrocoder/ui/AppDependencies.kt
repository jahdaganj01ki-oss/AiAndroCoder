package ai.aiandrocoder.ui

import ai.aiandrocoder.data.config.ConfigStore
import ai.aiandrocoder.data.projects.ProjectStore
import ai.aiandrocoder.data.secrets.SecretStore
import ai.aiandrocoder.data.stats.AccountStatsStore
import ai.aiandrocoder.providers.RoutingLlmClient
import ai.aiandrocoder.core.llm.LlmClient

/** Everything the UI needs, wired in the app module. */
interface AppDependencies {
    val configRepository: ConfigStore
    val secretStore: SecretStore
    val statsStore: AccountStatsStore
    val llmClient: LlmClient
    val routingClient: RoutingLlmClient
    val projectStore: ProjectStore
    val githubApi: ai.aiandrocoder.github.GitHubApi
    val repoSync: ai.aiandrocoder.github.RepoSync
}

/** Secret-store key of the GitHub token (PAT or OAuth token). */
const val GITHUB_TOKEN_REF: String = "github_token"
