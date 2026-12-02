package ai.aicoder.data

import android.content.Context
import android.net.Uri
import ai.aicoder.core.AppLog
import androidx.documentfile.provider.DocumentFile

/** A file/dir entry within the project folder. */
data class ProjectNode(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
)

/**
 * File access over the Storage Access Framework. The user-picked project folder
 * is held with a persistable URI permission; all agent file operations are
 * scoped to that subtree. No shell access is provided.
 */
class ProjectStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("project", Context.MODE_PRIVATE)

    fun currentUriString(): String? = prefs.getString("tree_uri", null)

    fun currentUri(): Uri? = currentUriString()?.let { Uri.parse(it) }

    /** Persist the chosen folder and take a persistable read/write permission. */
    fun setFolder(uri: Uri) {
        val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
            android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (t: Throwable) {
            AppLog.w("takePersistableUriPermission failed", t)
        }
        prefs.edit().putString("tree_uri", uri.toString()).apply()
    }

    fun clearFolder() {
        prefs.edit().remove("tree_uri").apply()
    }

    fun hasFolder(): Boolean = currentUri() != null

    private fun root(): DocumentFile? {
        val uri = currentUri() ?: return null
        return DocumentFile.fromTreeUri(context, uri)
    }

    private fun resolve(path: String): DocumentFile? {
        val rootDoc = root() ?: return null
        val normalized = path.trim().trim('/')
        if (normalized.isEmpty()) return rootDoc
        var node = rootDoc
        for (segment in normalized.split('/')) {
            if (segment.isEmpty()) continue
            node = node.findFile(segment) ?: return null
        }
        return node
    }

    fun exists(path: String): Boolean = resolve(path) != null

    fun isDirectory(path: String): Boolean = resolve(path)?.isDirectory ?: false

    /** Recursively create parent directories for a file path; returns the file node. */
    private fun createFile(path: String): DocumentFile {
        val rootDoc = root() ?: error("No project folder selected")
        val normalized = path.trim().trim('/')
        val segments = normalized.split('/').filter { it.isNotEmpty() }
        var node = rootDoc
        for (i in segments.indices) {
            val name = segments[i]
            val existing = node.findFile(name)
            if (existing != null) {
                node = existing
            } else if (i == segments.size - 1) {
                node = node.createFile("application/octet-stream", name)
                    ?: error("Failed to create file $name")
            } else {
                node = node.createDirectory(name) ?: error("Failed to create dir $name")
            }
        }
        return node
    }

    fun read(path: String): String {
        val node = resolve(path) ?: throw FileNotFoundException("Not found: $path")
        if (node.isDirectory) throw IllegalArgumentException("Is a directory: $path")
        return context.contentResolver.openInputStream(node.uri)?.use { stream ->
            stream.readBytes().decodeToString()
        } ?: throw java.io.IOException("Cannot open: $path")
    }

    fun write(path: String, content: String) {
        val node = createFile(path)
        context.contentResolver.openOutputStream(node.uri, "wt")?.use { out ->
            out.write(content.toByteArray())
        } ?: throw java.io.IOException("Cannot write: $path")
    }

    /** Patch edit: replace the first occurrence of [oldText] with [newText]. */
    fun edit(path: String, oldText: String, newText: String) {
        val current = read(path)
        val idx = current.indexOf(oldText)
        if (idx < 0) throw IllegalArgumentException("Patch target not found in $path")
        val updated = current.substring(0, idx) + newText + current.substring(idx + oldText.length)
        write(path, updated)
    }

    fun list(path: String = ""): List<ProjectNode> {
        val dir = resolve(path) ?: throw FileNotFoundException("Not found: $path")
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles().orEmpty().map { f ->
            ProjectNode(
                name = f.name ?: "",
                path = if (path.isBlank()) f.name ?: "" else "${path.trim('/')}/${f.name}",
                isDirectory = f.isDirectory,
                sizeBytes = if (f.isDirectory) 0 else f.length(),
            )
        }.sortedWith(compareByDescending<ProjectNode> { it.isDirectory }.thenBy { it.name })
    }
}