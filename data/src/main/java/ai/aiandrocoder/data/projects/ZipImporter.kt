package ai.aiandrocoder.data.projects

import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Imports a ZIP archive (GitHub zipball or a user file) into a project
 * folder. GitHub zipballs wrap everything in one top folder
 * ("owner-repo-sha/") which is stripped. Paths escaping the target folder
 * (zip slip) and oversized entries are rejected.
 */
object ZipImporter {

    private const val MAX_ENTRY_BYTES = 10L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 100L * 1024 * 1024

    data class ImportResult(val fileCount: Int, val skipped: List<String>)

    fun importZip(bytes: ByteArray, targetDir: File): ImportResult {
        targetDir.mkdirs()
        val root = targetDir.canonicalFile
        val entries = mutableListOf<Pair<String, ByteArray>>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val content = zip.readBytes()
                    total += content.size
                    require(total <= MAX_TOTAL_BYTES) { "Das Archiv ist zu groß (über 100 MB)." }
                    entries += entry.name to content
                }
                entry = zip.nextEntry
            }
        }
        require(entries.isNotEmpty()) { "Das Archiv enthält keine Dateien." }

        // Strip a single shared top folder (GitHub zipball layout).
        val firstSegments = entries.map { it.first.substringBefore('/') }.distinct()
        val stripPrefix = if (firstSegments.size == 1 && entries.all { it.first.contains('/') }) {
            firstSegments[0] + "/"
        } else ""

        var written = 0
        val skipped = mutableListOf<String>()
        for ((rawName, content) in entries) {
            val name = rawName.removePrefix(stripPrefix)
            if (name.isBlank()) continue
            if (content.size > MAX_ENTRY_BYTES) {
                skipped += name
                continue
            }
            val target = File(root, name).canonicalFile
            require(target.path.startsWith(root.path + File.separator)) {
                "Unsicherer Pfad im Archiv: $rawName"
            }
            target.parentFile?.mkdirs()
            target.writeBytes(content)
            written++
        }
        return ImportResult(written, skipped)
    }
}
