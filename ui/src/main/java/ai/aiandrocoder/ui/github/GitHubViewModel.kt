package ai.aiandrocoder.ui.github

import ai.aiandrocoder.agent.ProjectFiles
import ai.aiandrocoder.agent.SnapshotManager
import ai.aiandrocoder.core.config.AppConfig
import ai.aiandrocoder.data.projects.ProjectRecord
import ai.aiandrocoder.data.projects.ZipImporter
import ai.aiandrocoder.github.DevicePollResult
import ai.aiandrocoder.github.GitHubRepo
import ai.aiandrocoder.github.GitHubResult
import ai.aiandrocoder.github.RepoFile
import ai.aiandrocoder.ui.AppDependencies
import ai.aiandrocoder.ui.GITHUB_TOKEN_REF
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GitHubUiState(
    val connectedLogin: String? = null,
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val repos: List<GitHubRepo> = emptyList(),
    val loadingRepos: Boolean = false,
    val deviceUserCode: String? = null,
    val deviceVerificationUrl: String? = null,
    val importingRepo: String? = null,
    val pushing: Boolean = false,
    val lastPrUrl: String? = null,
    val clientId: String = ""
)

/**
 * GitHub connection (PAT or OAuth device flow), repo import as local
 * project, and push/PR for linked projects. Tokens only ever live in the
 * Keystore secret store.
 */
class GitHubViewModel(private val deps: AppDependencies) : ViewModel() {

    private val _state = MutableStateFlow(GitHubUiState())
    val state: StateFlow<GitHubUiState> = _state.asStateFlow()

    private var config: AppConfig = AppConfig()
    private var pollJob: Job? = null

    init {
        viewModelScope.launch {
            deps.configRepository.config.collect {
                config = it
                _state.update { state ->
                    state.copy(connectedLogin = it.githubLogin, clientId = it.githubClientId)
                }
            }
        }
    }

    /** Called when the GitHub screen opens: verifies a stored token. */
    fun refreshConnection() {
        if (config.githubLogin == null) return
        viewModelScope.launch {
            when (val result = deps.githubApi.getUser()) {
                is GitHubResult.Success -> {
                    _state.update { it.copy(connectedLogin = result.value.login, error = null) }
                    loadRepos()
                }
                is GitHubResult.Failure -> {
                    if (result.unauthorized) {
                        deps.secretStore.remove(GITHUB_TOKEN_REF)
                        saveConfig(config.copy(githubLogin = null))
                    }
                    _state.update { it.copy(error = result.message) }
                }
            }
        }
    }

    fun connectWithPat(token: String) {
        if (token.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, message = null) }
            deps.secretStore.put(GITHUB_TOKEN_REF, token.trim())
            when (val result = deps.githubApi.getUser()) {
                is GitHubResult.Success -> {
                    saveConfig(config.copy(githubLogin = result.value.login))
                    _state.update {
                        it.copy(busy = false, connectedLogin = result.value.login, message = "Verbunden als ${result.value.login}.")
                    }
                    loadRepos()
                }
                is GitHubResult.Failure -> {
                    deps.secretStore.remove(GITHUB_TOKEN_REF)
                    _state.update { it.copy(busy = false, error = result.message) }
                }
            }
        }
    }

    fun startDeviceFlow(clientId: String) {
        if (clientId.isBlank()) {
            _state.update { it.copy(error = "Trage zuerst die Client-ID deiner GitHub-OAuth-App ein (oder nutze ein PAT).") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, message = null) }
            saveConfig(config.copy(githubClientId = clientId.trim()))
            when (val result = deps.githubApi.requestDeviceCode(clientId.trim())) {
                is GitHubResult.Failure -> _state.update { it.copy(busy = false, error = result.message) }
                is GitHubResult.Success -> {
                    val code = result.value
                    _state.update {
                        it.copy(
                            busy = false,
                            deviceUserCode = code.userCode,
                            deviceVerificationUrl = code.verificationUrl,
                            message = "Öffne ${code.verificationUrl} und gib den Code ein."
                        )
                    }
                    pollJob?.cancel()
                    pollJob = viewModelScope.launch {
                        var intervalMs = code.intervalSeconds * 1000L
                        val deadline = System.currentTimeMillis() + code.expiresInSeconds * 1000L
                        while (System.currentTimeMillis() < deadline) {
                            delay(intervalMs)
                            when (val poll = deps.githubApi.pollDeviceToken(clientId.trim(), code.deviceCode)) {
                                is DevicePollResult.Token -> {
                                    deps.secretStore.put(GITHUB_TOKEN_REF, poll.accessToken)
                                    _state.update { it.copy(deviceUserCode = null, deviceVerificationUrl = null) }
                                    refreshConnection()
                                    return@launch
                                }
                                DevicePollResult.Pending -> Unit
                                DevicePollResult.SlowDown -> intervalMs += 5000
                                is DevicePollResult.Failed -> {
                                    _state.update { it.copy(error = poll.message, deviceUserCode = null) }
                                    return@launch
                                }
                            }
                        }
                        _state.update { it.copy(error = "Der Code ist abgelaufen. Starte die Verbindung neu.", deviceUserCode = null) }
                    }
                }
            }
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            pollJob?.cancel()
            deps.secretStore.remove(GITHUB_TOKEN_REF)
            saveConfig(config.copy(githubLogin = null))
            _state.update {
                it.copy(connectedLogin = null, repos = emptyList(), message = "GitHub-Verbindung getrennt.", error = null)
            }
        }
    }

    fun loadRepos() {
        viewModelScope.launch {
            _state.update { it.copy(loadingRepos = true) }
            when (val result = deps.githubApi.listRepos()) {
                is GitHubResult.Success -> _state.update { it.copy(repos = result.value, loadingRepos = false) }
                is GitHubResult.Failure -> _state.update { it.copy(loadingRepos = false, error = result.message) }
            }
        }
    }

    /** Creates a repo on GitHub and returns it through [onCreated]. */
    fun createRepo(name: String, isPrivate: Boolean, onCreated: (GitHubRepo) -> Unit) {
        if (name.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            when (val result = deps.githubApi.createRepo(name.trim(), "Erstellt mit AiAndroCoder", isPrivate)) {
                is GitHubResult.Success -> {
                    _state.update { it.copy(busy = false, message = "Repo ${result.value.fullName} angelegt.") }
                    loadRepos()
                    onCreated(result.value)
                }
                is GitHubResult.Failure -> _state.update { it.copy(busy = false, error = result.message) }
            }
        }
    }

    /**
     * Imports a repo as a local project: creates the project record, then
     * downloads the zipball of the default branch into its folder.
     */
    fun importRepo(repo: GitHubRepo, onImported: (ProjectRecord) -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(importingRepo = repo.fullName, error = null, message = null) }
            val record = deps.projectStore.createProject(repo.name, "compose", "BALANCED")
            val dir = deps.projectStore.projectDir(record.id)
            val baseSha = when (val sha = deps.githubApi.getBranchSha(repo.owner, repo.name, repo.defaultBranch)) {
                is GitHubResult.Success -> sha.value
                is GitHubResult.Failure -> {
                    _state.update { it.copy(importingRepo = null, error = sha.message) }
                    return@launch
                }
            }
            when (val zip = deps.githubApi.downloadZipball(repo.owner, repo.name, repo.defaultBranch)) {
                is GitHubResult.Failure -> _state.update { it.copy(importingRepo = null, error = zip.message) }
                is GitHubResult.Success -> {
                    val import = runCatching { ZipImporter.importZip(zip.value, dir) }
                    import.onFailure { e ->
                        _state.update { it.copy(importingRepo = null, error = "Import fehlgeschlagen: ${e.message}") }
                        return@launch
                    }
                    val linked = record.copy(
                        repoFullName = repo.fullName,
                        repoBranch = repo.defaultBranch,
                        baseCommitSha = baseSha
                    )
                    deps.projectStore.updateProject(linked)
                    _state.update {
                        it.copy(
                            importingRepo = null,
                            message = "${repo.fullName} importiert (${import.getOrThrow().fileCount} Dateien)."
                        )
                    }
                    onImported(linked)
                }
            }
        }
    }

    /** Pushes the project's files to a fresh agent/... work branch. */
    fun pushProject(record: ProjectRecord, onPushed: (ProjectRecord) -> Unit) {
        val fullName = record.repoFullName ?: return
        val branch = record.repoBranch ?: "main"
        val owner = fullName.substringBefore('/')
        val repo = fullName.substringAfter('/')
        viewModelScope.launch {
            _state.update { it.copy(pushing = true, error = null, message = null, lastPrUrl = null) }
            val dir = deps.projectStore.projectDir(record.id)
            SnapshotManager(ProjectFiles(dir)).createSnapshot("Vor Push")
            val files = collectFiles(dir)
            val suffix = record.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-') +
                "-" + System.currentTimeMillis() / 1000
            when (val result = deps.repoSync.pushProject(
                owner, repo, branch, record.baseCommitSha, suffix,
                "AiAndroCoder: ${record.name}", files
            )) {
                is GitHubResult.Success -> {
                    val updated = record.copy(lastPushBranch = result.value.branch)
                    deps.projectStore.updateProject(updated)
                    _state.update {
                        it.copy(
                            pushing = false,
                            message = "Gepusht auf Branch ${result.value.branch} (${result.value.fileCount} Dateien). $branch bleibt unverändert."
                        )
                    }
                    onPushed(updated)
                }
                is GitHubResult.Failure -> _state.update { it.copy(pushing = false, error = result.message) }
            }
        }
    }

    fun createPullRequest(record: ProjectRecord) {
        val fullName = record.repoFullName ?: return
        val head = record.lastPushBranch ?: return
        val base = record.repoBranch ?: "main"
        viewModelScope.launch {
            _state.update { it.copy(pushing = true, error = null) }
            when (val result = deps.githubApi.createPullRequest(
                fullName.substringBefore('/'), fullName.substringAfter('/'),
                "AiAndroCoder: ${record.name}", head, base,
                "Erstellt mit AiAndroCoder aus dem Projekt ${record.name}."
            )) {
                is GitHubResult.Success -> _state.update {
                    it.copy(pushing = false, lastPrUrl = result.value.url, message = "PR #${result.value.number} erstellt.")
                }
                is GitHubResult.Failure -> _state.update { it.copy(pushing = false, error = result.message) }
            }
        }
    }

    private fun collectFiles(dir: File): List<RepoFile> {
        val files = ProjectFiles(dir)
        return files.listFiles().mapNotNull { path ->
            val file = File(dir, path)
            if (file.length() > 5L * 1024 * 1024) null else RepoFile(path, file.readBytes())
        }
    }

    private suspend fun saveConfig(updated: AppConfig) {
        config = updated
        deps.configRepository.save(updated)
    }

    class Factory(private val deps: AppDependencies) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = GitHubViewModel(deps) as T
    }
}
