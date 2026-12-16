package ai.aiandrocoder.github

/**
 * GitHub integration lives in this module: OAuth device flow, repository
 * sync through the Git Data API, and GitHub Actions access. Implemented
 * from milestone M4 on.
 */
object GitHubInfo {
    const val API_BASE_URL: String = "https://api.github.com"
    const val DEVICE_CODE_URL: String = "https://github.com/login/device/code"
    const val DEVICE_VERIFICATION_URL: String = "https://github.com/login/device"
    val OAUTH_SCOPES: List<String> = listOf("repo", "workflow")
}
