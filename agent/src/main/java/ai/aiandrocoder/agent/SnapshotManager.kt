package ai.aiandrocoder.agent

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** One snapshot: full copy of the project files plus a manifest. */
@Serializable
data class SnapshotManifest(
    val id: String,
    val label: String,
    val createdAt: Long,
    val files: List<String>
)

/**
 * Snapshot before every agent run; "Rückgängig" restores the newest one
 * exactly, including deleting files the run created. At most [MAX_SNAPSHOTS]
 * snapshots are kept.
 */
class SnapshotManager(
    private val files: ProjectFiles,
    private val clock: () -> Long = System::currentTimeMillis
) {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val snapshotRoot: File get() = File(files.root, ProjectFiles.SNAPSHOT_DIR)

    fun createSnapshot(label: String): SnapshotManifest {
        val id = clock().toString()
        val dir = File(snapshotRoot, id)
        dir.mkdirs()
        val paths = files.listFiles()
        for (path in paths) {
            val source = files.resolve(path) ?: continue
            val target = File(dir, path)
            target.parentFile?.mkdirs()
            source.copyTo(target, overwrite = true)
        }
        val manifest = SnapshotManifest(id = id, label = label, createdAt = clock(), files = paths)
        File(dir, MANIFEST_NAME).writeText(json.encodeToString(manifest))
        prune()
        return manifest
    }

    fun listSnapshots(): List<SnapshotManifest> {
        if (!snapshotRoot.exists()) return emptyList()
        return snapshotRoot.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { dir ->
                val manifestFile = File(dir, MANIFEST_NAME)
                if (!manifestFile.exists()) null
                else runCatching { json.decodeFromString<SnapshotManifest>(manifestFile.readText()) }.getOrNull()
            }
            ?.sortedByDescending { it.createdAt }
            ?: emptyList()
    }

    fun latestSnapshot(): SnapshotManifest? = listSnapshots().firstOrNull()

    /** Restores the newest snapshot; returns false when none exists. */
    fun restoreLatest(): Boolean {
        val manifest = latestSnapshot() ?: return false
        val dir = File(snapshotRoot, manifest.id)
        val keep = manifest.files.toSet()
        // Remove files the run created after the snapshot.
        for (path in files.listFiles()) {
            if (path !in keep) files.resolve(path)?.delete()
        }
        for (path in manifest.files) {
            val source = File(dir, path)
            val target = files.resolve(path) ?: continue
            if (!source.exists()) continue
            target.parentFile?.mkdirs()
            source.copyTo(target, overwrite = true)
        }
        // The restored snapshot is consumed so a second undo goes further back.
        dir.deleteRecursively()
        return true
    }

    private fun prune() {
        val all = listSnapshots()
        if (all.size <= MAX_SNAPSHOTS) return
        all.drop(MAX_SNAPSHOTS).forEach { File(snapshotRoot, it.id).deleteRecursively() }
    }

    companion object {
        const val MANIFEST_NAME = "manifest.json"
        const val MAX_SNAPSHOTS = 10
    }
}
