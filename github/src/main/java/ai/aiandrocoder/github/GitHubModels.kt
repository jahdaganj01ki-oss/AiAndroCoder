package ai.aiandrocoder.github

import kotlinx.serialization.Serializable

/** Result wrapper for GitHub calls with German, user-facing error text. */
sealed class GitHubResult<out T> {
    data class Success<T>(val value: T) : GitHubResult<T>()
    data class Failure(val message: String, val unauthorized: Boolean = false) : GitHubResult<Nothing>()
}

data class GitHubUser(val login: String, val name: String?)

data class GitHubRepo(
    val fullName: String,
    val name: String,
    val owner: String,
    val isPrivate: Boolean,
    val defaultBranch: String,
    val description: String?
)

data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val intervalSeconds: Int,
    val expiresInSeconds: Int
)

sealed class DevicePollResult {
    data class Token(val accessToken: String) : DevicePollResult()
    object Pending : DevicePollResult()
    object SlowDown : DevicePollResult()
    data class Failed(val message: String) : DevicePollResult()
}

/** One file of a push: project-relative path plus raw content. */
data class RepoFile(val path: String, val content: ByteArray) {
    override fun equals(other: Any?): Boolean =
        other is RepoFile && path == other.path && content.contentEquals(other.content)

    override fun hashCode(): Int = 31 * path.hashCode() + content.contentHashCode()
}

data class PushResult(val branch: String, val commitSha: String, val fileCount: Int)

data class PullRequestInfo(val number: Int, val url: String, val title: String)

@Serializable
internal data class UserWire(val login: String, val name: String? = null)

@Serializable
internal data class RepoWire(
    val full_name: String,
    val name: String,
    val owner: OwnerWire,
    val private: Boolean = false,
    val default_branch: String = "main",
    val description: String? = null
)

@Serializable
internal data class OwnerWire(val login: String)

@Serializable
internal data class CreateRepoWire(val name: String, val description: String? = null, val private: Boolean = false, val auto_init: Boolean = true)

@Serializable
internal data class RefWire(val ref: String, val `object`: RefObjectWire)

@Serializable
internal data class RefObjectWire(val sha: String, val type: String = "commit")

@Serializable
internal data class CreateBlobWire(val content: String, val encoding: String = "base64")

@Serializable
internal data class ShaWire(val sha: String)

@Serializable
internal data class TreeEntryWire(val path: String, val mode: String = "100644", val type: String = "blob", val sha: String)

@Serializable
internal data class CreateTreeWire(val tree: List<TreeEntryWire>)

@Serializable
internal data class CreateCommitWire(val message: String, val tree: String, val parents: List<String>)

@Serializable
internal data class CreateRefWire(val ref: String, val sha: String)

@Serializable
internal data class UpdateRefWire(val sha: String, val force: Boolean = false)

@Serializable
internal data class CreatePullWire(val title: String, val head: String, val base: String, val body: String = "")

@Serializable
internal data class PullWire(val number: Int, val html_url: String, val title: String)

@Serializable
internal data class DeviceCodeWire(
    val device_code: String,
    val user_code: String,
    val verification_uri: String,
    val interval: Int = 5,
    val expires_in: Int = 900
)

@Serializable
internal data class TokenWire(
    val access_token: String? = null,
    val error: String? = null,
    val error_description: String? = null
)
