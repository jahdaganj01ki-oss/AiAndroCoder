package ai.aiandrocoder.data.projects

import ai.aiandrocoder.core.llm.ChatMessage
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Metadata of one local project; the files themselves live in its folder. */
@Serializable
data class ProjectRecord(
    val id: String,
    val name: String,
    val stack: String = "compose",
    val autonomy: String = "BALANCED",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** Direct model choice for the agent; null means the coder alias decides. */
    val modelProviderId: String? = null,
    val modelId: String? = null,
    /** Linked GitHub repository ("owner/name"); null for purely local projects. */
    val repoFullName: String? = null,
    val repoBranch: String? = null,
    /** Branch commit the local copy is based on (conflict check before push). */
    val baseCommitSha: String? = null,
    /** Last work branch pushed from this project. */
    val lastPushBranch: String? = null
)

@Serializable
private data class ProjectIndex(val projects: List<ProjectRecord> = emptyList())

/**
 * Local project storage: one folder per project under [baseDir], a JSON
 * index for metadata and one JSON session file per project holding the
 * chat history (including tool calls). No secrets ever land here.
 */
interface ProjectStore {
    suspend fun listProjects(): List<ProjectRecord>
    suspend fun createProject(name: String, stack: String, autonomy: String): ProjectRecord
    suspend fun updateProject(record: ProjectRecord)
    suspend fun deleteProject(projectId: String)
    fun projectDir(projectId: String): File
    suspend fun loadSession(projectId: String): List<ChatMessage>
    suspend fun saveSession(projectId: String, messages: List<ChatMessage>)
}

class FileProjectStore(
    private val baseDir: File,
    private val clock: () -> Long = System::currentTimeMillis
) : ProjectStore {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val indexFile: File get() = File(baseDir, "projects.json")

    override fun projectDir(projectId: String): File = File(baseDir, projectId)

    override suspend fun listProjects(): List<ProjectRecord> = withContext(Dispatchers.IO) {
        readIndex().sortedByDescending { it.updatedAt }
    }

    override suspend fun createProject(name: String, stack: String, autonomy: String): ProjectRecord =
        withContext(Dispatchers.IO) {
            val now = clock()
            val record = ProjectRecord(
                id = UUID.randomUUID().toString(),
                name = name.ifBlank { "Neues Projekt" },
                stack = stack,
                autonomy = autonomy,
                createdAt = now,
                updatedAt = now
            )
            projectDir(record.id).mkdirs()
            writeIndex(readIndex() + record)
            record
        }

    override suspend fun updateProject(record: ProjectRecord) {
        withContext(Dispatchers.IO) {
            val updated = record.copy(updatedAt = clock())
            writeIndex(readIndex().map { if (it.id == record.id) updated else it })
        }
    }

    override suspend fun deleteProject(projectId: String) {
        withContext(Dispatchers.IO) {
            projectDir(projectId).deleteRecursively()
            writeIndex(readIndex().filterNot { it.id == projectId })
        }
    }

    override suspend fun loadSession(projectId: String): List<ChatMessage> = withContext(Dispatchers.IO) {
        val file = sessionFile(projectId)
        if (!file.exists()) return@withContext emptyList()
        runCatching { json.decodeFromString<List<ChatMessage>>(file.readText()) }.getOrDefault(emptyList())
    }

    override suspend fun saveSession(projectId: String, messages: List<ChatMessage>) {
        withContext(Dispatchers.IO) {
            val file = sessionFile(projectId)
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(messages))
        }
    }

    private fun sessionFile(projectId: String): File =
        File(baseDir, "$projectId-session.json")

    private fun readIndex(): List<ProjectRecord> {
        if (!indexFile.exists()) return emptyList()
        return runCatching { json.decodeFromString<ProjectIndex>(indexFile.readText()).projects }
            .getOrDefault(emptyList())
    }

    private fun writeIndex(projects: List<ProjectRecord>) {
        baseDir.mkdirs()
        indexFile.writeText(json.encodeToString(ProjectIndex(projects)))
    }
}
