package ai.aiandrocoder.github

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import java.util.Base64
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * GitHub REST client (Git Data API for sync, ZIP download for import,
 * OAuth device flow for sign-in). The token comes from the caller and is
 * never logged; HTTP 401 maps to a clear reconnect hint.
 */
class GitHubApi(
    private val httpClient: HttpClient,
    private val tokenProvider: () -> String?,
    private val apiBaseUrl: String = GitHubInfo.API_BASE_URL,
    private val deviceCodeUrl: String = GitHubInfo.DEVICE_CODE_URL,
    private val tokenUrl: String = "https://github.com/login/oauth/access_token"
) {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    suspend fun getUser(): GitHubResult<GitHubUser> =
        request { token ->
            val response = httpClient.get("$apiBaseUrl/user") { auth(token) }
            if (!response.status.isSuccess()) return@request failure(response)
            val wire = json.decodeFromString<UserWire>(response.bodyAsText())
            GitHubResult.Success(GitHubUser(wire.login, wire.name))
        }

    suspend fun listRepos(): GitHubResult<List<GitHubRepo>> =
        request { token ->
            val response = httpClient.get("$apiBaseUrl/user/repos?per_page=100&sort=updated") { auth(token) }
            if (!response.status.isSuccess()) return@request failure(response)
            val wires = json.decodeFromString<List<RepoWire>>(response.bodyAsText())
            GitHubResult.Success(wires.map { it.toRepo() })
        }

    suspend fun createRepo(name: String, description: String?, isPrivate: Boolean): GitHubResult<GitHubRepo> =
        request { token ->
            val response = httpClient.post("$apiBaseUrl/user/repos") {
                auth(token)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateRepoWire(name, description, isPrivate)))
            }
            if (!response.status.isSuccess()) return@request failure(response)
            val wire = json.decodeFromString<RepoWire>(response.bodyAsText())
            GitHubResult.Success(wire.toRepo())
        }

    /** Current commit SHA of a branch, or null when the branch does not exist. */
    suspend fun getBranchSha(owner: String, repo: String, branch: String): GitHubResult<String?> =
        request { token ->
            val response = httpClient.get("$apiBaseUrl/repos/$owner/$repo/git/ref/heads/$branch") { auth(token) }
            if (response.status.value == 404) return@request GitHubResult.Success(null)
            if (!response.status.isSuccess()) return@request failure(response)
            val wire = json.decodeFromString<RefWire>(response.bodyAsText())
            GitHubResult.Success(wire.`object`.sha)
        }

    suspend fun downloadZipball(owner: String, repo: String, branch: String): GitHubResult<ByteArray> =
        request { token ->
            val response = httpClient.get("$apiBaseUrl/repos/$owner/$repo/zipball/$branch") { auth(token) }
            if (!response.status.isSuccess()) return@request failure(response)
            GitHubResult.Success(response.bodyAsBytes())
        }

    /**
     * Pushes [files] as one commit on a fresh work branch `agent/<suffix>`
     * whose parent is [baseSha]. The caller checks the base SHA against the
     * remote branch first (conflict protection lives in [RepoSync]).
     */
    suspend fun pushToWorkBranch(
        owner: String,
        repo: String,
        baseSha: String,
        branchSuffix: String,
        message: String,
        files: List<RepoFile>
    ): GitHubResult<PushResult> = request { token ->
        val commitSha = when (val commit = createCommitSha(token, owner, repo, baseSha, message, files)) {
            is GitHubResult.Success -> commit.value
            is GitHubResult.Failure -> return@request commit
        }
        val branch = "agent/$branchSuffix"
        val refResponse = httpClient.post("$apiBaseUrl/repos/$owner/$repo/git/refs") {
            auth(token)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(CreateRefWire("refs/heads/$branch", commitSha)))
        }
        if (!refResponse.status.isSuccess()) return@request failure(refResponse)
        GitHubResult.Success(PushResult(branch, commitSha, files.size))
    }

    /**
     * Pushes [files] as one commit directly onto [branch] (no pull request):
     * the branch ref moves to the new commit whose parent is [baseSha].
     * The ref update is not forced, so a moved remote branch fails safely.
     */
    suspend fun pushToBranch(
        owner: String,
        repo: String,
        branch: String,
        baseSha: String,
        message: String,
        files: List<RepoFile>
    ): GitHubResult<PushResult> = request { token ->
        val commitSha = when (val commit = createCommitSha(token, owner, repo, baseSha, message, files)) {
            is GitHubResult.Success -> commit.value
            is GitHubResult.Failure -> return@request commit
        }
        val refResponse = httpClient.patch("$apiBaseUrl/repos/$owner/$repo/git/refs/heads/$branch") {
            auth(token)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(UpdateRefWire(commitSha)))
        }
        if (!refResponse.status.isSuccess()) return@request failure(refResponse)
        GitHubResult.Success(PushResult(branch, commitSha, files.size))
    }

    /** Uploads blobs and a tree, then creates the commit on top of [baseSha]. */
    private suspend fun createCommitSha(
        token: String,
        owner: String,
        repo: String,
        baseSha: String,
        message: String,
        files: List<RepoFile>
    ): GitHubResult<String> {
        val entries = mutableListOf<TreeEntryWire>()
        for (file in files) {
            val blobResponse = httpClient.post("$apiBaseUrl/repos/$owner/$repo/git/blobs") {
                auth(token)
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateBlobWire(Base64.getEncoder().encodeToString(file.content))
                    )
                )
            }
            if (!blobResponse.status.isSuccess()) return failure(blobResponse)
            val blobSha = json.decodeFromString<ShaWire>(blobResponse.bodyAsText()).sha
            entries += TreeEntryWire(path = file.path, sha = blobSha)
        }
        val treeResponse = httpClient.post("$apiBaseUrl/repos/$owner/$repo/git/trees") {
            auth(token)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(CreateTreeWire(entries)))
        }
        if (!treeResponse.status.isSuccess()) return failure(treeResponse)
        val treeSha = json.decodeFromString<ShaWire>(treeResponse.bodyAsText()).sha

        val commitResponse = httpClient.post("$apiBaseUrl/repos/$owner/$repo/git/commits") {
            auth(token)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(CreateCommitWire(message, treeSha, listOf(baseSha))))
        }
        if (!commitResponse.status.isSuccess()) return failure(commitResponse)
        return GitHubResult.Success(json.decodeFromString<ShaWire>(commitResponse.bodyAsText()).sha)
    }

    suspend fun createPullRequest(
        owner: String,
        repo: String,
        title: String,
        headBranch: String,
        baseBranch: String,
        body: String
    ): GitHubResult<PullRequestInfo> = request { token ->
        val response = httpClient.post("$apiBaseUrl/repos/$owner/$repo/pulls") {
            auth(token)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(CreatePullWire(title, headBranch, baseBranch, body)))
        }
        if (!response.status.isSuccess()) return@request failure(response)
        val wire = json.decodeFromString<PullWire>(response.bodyAsText())
        GitHubResult.Success(PullRequestInfo(wire.number, wire.html_url, wire.title))
    }

    // --- OAuth device flow -------------------------------------------------

    suspend fun requestDeviceCode(clientId: String): GitHubResult<DeviceCode> = try {
        val response = httpClient.post(deviceCodeUrl) {
            header(HttpHeaders.Accept, "application/json")
            contentType(ContentType.Application.Json)
            setBody("""{"client_id":"$clientId","scope":"${GitHubInfo.OAUTH_SCOPES.joinToString(" ")}"}""")
        }
        if (!response.status.isSuccess()) {
            GitHubResult.Failure("Device-Code konnte nicht angefordert werden (HTTP ${response.status.value}). Prüfe die Client-ID deiner OAuth-App.")
        } else {
            val wire = json.decodeFromString<DeviceCodeWire>(response.bodyAsText())
            GitHubResult.Success(
                DeviceCode(wire.device_code, wire.user_code, wire.verification_uri, wire.interval, wire.expires_in)
            )
        }
    } catch (e: Exception) {
        GitHubResult.Failure("Netzwerkfehler beim Device-Flow: ${e.message}")
    }

    suspend fun pollDeviceToken(clientId: String, deviceCode: String): DevicePollResult = try {
        val response = httpClient.post(tokenUrl) {
            header(HttpHeaders.Accept, "application/json")
            contentType(ContentType.Application.Json)
            setBody(
                """{"client_id":"$clientId","device_code":"$deviceCode","grant_type":"urn:ietf:params:oauth:grant-type:device_code"}"""
            )
        }
        val wire = json.decodeFromString<TokenWire>(response.bodyAsText())
        when {
            wire.access_token != null -> DevicePollResult.Token(wire.access_token)
            wire.error == "authorization_pending" -> DevicePollResult.Pending
            wire.error == "slow_down" -> DevicePollResult.SlowDown
            wire.error == "expired_token" -> DevicePollResult.Failed("Der Code ist abgelaufen. Starte die Verbindung neu.")
            wire.error == "access_denied" -> DevicePollResult.Failed("Die Verbindung wurde auf GitHub abgelehnt.")
            else -> DevicePollResult.Failed(wire.error_description ?: "Unbekannter Fehler beim Device-Flow.")
        }
    } catch (e: Exception) {
        DevicePollResult.Failed("Netzwerkfehler beim Device-Flow: ${e.message}")
    }

    // --- helpers -----------------------------------------------------------

    private fun io.ktor.client.request.HttpRequestBuilder.auth(token: String) {
        header(HttpHeaders.Authorization, "Bearer $token")
        header(HttpHeaders.Accept, "application/vnd.github+json")
        header("X-GitHub-Api-Version", "2022-11-28")
    }

    private suspend fun <T> request(block: suspend (String) -> GitHubResult<T>): GitHubResult<T> {
        val token = tokenProvider()
            ?: return GitHubResult.Failure("Nicht mit GitHub verbunden. Verbinde dich zuerst im GitHub-Bereich.", unauthorized = true)
        return try {
            block(token)
        } catch (e: Exception) {
            GitHubResult.Failure("Netzwerkfehler bei der GitHub-Anfrage: ${e.message}")
        }
    }

    private suspend fun failure(response: HttpResponse): GitHubResult.Failure {
        val detail = runCatching { response.bodyAsText().take(200) }.getOrDefault("")
        return when (response.status.value) {
            401 -> GitHubResult.Failure(
                "GitHub hat die Anmeldung abgelehnt (401). Das Token ist ungültig oder abgelaufen — bitte neu verbinden.",
                unauthorized = true
            )
            403 -> GitHubResult.Failure("GitHub verweigert den Zugriff (403). Prüfe Token-Rechte (repo, workflow) oder das Rate-Limit. $detail")
            404 -> GitHubResult.Failure("Nicht gefunden (404). Prüfe Repo-Name und Token-Rechte. $detail")
            422 -> GitHubResult.Failure("GitHub konnte die Anfrage nicht verarbeiten (422). $detail")
            else -> GitHubResult.Failure("GitHub-Fehler (HTTP ${response.status.value}). $detail")
        }
    }

    private fun RepoWire.toRepo(): GitHubRepo = GitHubRepo(
        fullName = full_name,
        name = name,
        owner = owner.login,
        isPrivate = private,
        defaultBranch = default_branch,
        description = description
    )
}
