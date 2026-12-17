package ai.aiandrocoder.github

/**
 * Push orchestration with conflict protection: the remote branch SHA must
 * still equal the stored base SHA, otherwise the push stops with a clear
 * message instead of overwriting foreign changes.
 */
class RepoSync(private val api: GitHubApi) {

    suspend fun pushProject(
        owner: String,
        repo: String,
        baseBranch: String,
        baseSha: String?,
        branchSuffix: String,
        message: String,
        files: List<RepoFile>
    ): GitHubResult<PushResult> {
        if (files.isEmpty()) {
            return GitHubResult.Failure("Das Projekt enthält keine Dateien zum Pushen.")
        }
        val remoteSha = when (val result = api.getBranchSha(owner, repo, baseBranch)) {
            is GitHubResult.Success -> result.value
            is GitHubResult.Failure -> return result
        }
        if (remoteSha == null) {
            return GitHubResult.Failure("Der Branch \"$baseBranch\" existiert auf GitHub nicht (mehr). Importiere das Repo neu.")
        }
        if (baseSha != null && remoteSha != baseSha) {
            return GitHubResult.Failure(
                "Konflikt: Auf GitHub liegt ein neuerer Stand vor (Branch \"$baseBranch\" wurde seit dem Import geändert). " +
                    "Der Push wurde gestoppt, damit nichts überschrieben wird. Importiere das Repo neu, um den aktuellen Stand zu übernehmen."
            )
        }
        return api.pushToWorkBranch(owner, repo, remoteSha, branchSuffix, message, files)
    }
}
