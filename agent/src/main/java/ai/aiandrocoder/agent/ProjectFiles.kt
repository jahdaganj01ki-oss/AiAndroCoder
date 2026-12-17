package ai.aiandrocoder.agent

import java.io.File

/** Result of a sandbox file operation: either a value or a German error text for the model. */
sealed class FileResult<out T> {
    data class Ok<T>(val value: T) : FileResult<T>()
    data class Error(val message: String) : FileResult<Nothing>()
}

/**
 * Sandboxed file access for one project folder. Every path is checked
 * against escapes (absolute paths, "..", symlinks) before any IO happens,
 * and writes pass a secret scan so API keys never land in project files.
 */
class ProjectFiles(val root: File) {

    init {
        root.mkdirs()
    }

    private val rootCanonical: File get() = root.canonicalFile

    /** Resolves a project-relative path or returns null when it escapes the sandbox. */
    fun resolve(relativePath: String): File? {
        val cleaned = relativePath.trim().replace('\\', '/').trimStart('/')
        if (cleaned.isBlank()) return null
        if (cleaned.split('/').any { it == ".." }) return null
        val candidate = File(rootCanonical, cleaned).canonicalFile
        val rootPath = rootCanonical.path
        return if (candidate.path == rootPath || candidate.path.startsWith(rootPath + File.separator)) {
            candidate
        } else {
            null
        }
    }

    /** All project files as sorted relative paths, snapshots excluded. */
    fun listFiles(): List<String> {
        if (!root.exists()) return emptyList()
        return root.walkTopDown()
            .onEnter { dir -> dir.name != SNAPSHOT_DIR }
            .filter { it.isFile }
            .map { it.relativeTo(rootCanonical).path.replace('\\', '/') }
            .sorted()
            .toList()
    }

    fun read(relativePath: String): FileResult<String> {
        val file = resolve(relativePath) ?: return FileResult.Error("Pfad liegt außerhalb des Projekts: $relativePath")
        if (!file.exists() || !file.isFile) return FileResult.Error("Datei nicht gefunden: $relativePath")
        if (file.length() > MAX_READ_BYTES) return FileResult.Error("Datei ist zu groß zum Lesen: $relativePath")
        return FileResult.Ok(file.readText())
    }

    fun write(relativePath: String, content: String): FileResult<String> {
        val file = resolve(relativePath) ?: return FileResult.Error("Pfad liegt außerhalb des Projekts: $relativePath")
        SecretScan.findSecret(content)?.let {
            return FileResult.Error("Schreiben blockiert: Der Inhalt sieht nach einem geheimen Schlüssel aus ($it). Entferne den Schlüssel und versuche es erneut.")
        }
        if (content.length > MAX_WRITE_CHARS) return FileResult.Error("Inhalt ist zu groß für eine Datei.")
        file.parentFile?.mkdirs()
        file.writeText(content)
        return FileResult.Ok("Datei geschrieben: $relativePath (${content.length} Zeichen)")
    }

    /** Replaces [oldText] with [newText]; fails unless [oldText] occurs exactly once. */
    fun edit(relativePath: String, oldText: String, newText: String): FileResult<String> {
        val current = when (val r = read(relativePath)) {
            is FileResult.Ok -> r.value
            is FileResult.Error -> return r
        }
        val occurrences = current.split(oldText).size - 1
        if (occurrences == 0) return FileResult.Error("Der zu ersetzende Text wurde in $relativePath nicht gefunden.")
        if (occurrences > 1) return FileResult.Error("Der zu ersetzende Text kommt in $relativePath $occurrences-mal vor; bitte mehr Kontext angeben.")
        return write(relativePath, current.replace(oldText, newText))
    }

    /** Case-insensitive substring search across text files; returns "path:line: text" hits. */
    fun search(query: String, maxHits: Int = 50): FileResult<List<String>> {
        if (query.isBlank()) return FileResult.Error("Suchbegriff ist leer.")
        val hits = mutableListOf<String>()
        for (path in listFiles()) {
            if (hits.size >= maxHits) break
            val file = resolve(path) ?: continue
            if (file.length() > MAX_READ_BYTES) continue
            val lines = runCatching { file.readLines() }.getOrNull() ?: continue
            lines.forEachIndexed { index, line ->
                if (hits.size < maxHits && line.contains(query, ignoreCase = true)) {
                    hits += "$path:${index + 1}: ${line.trim().take(160)}"
                }
            }
        }
        return FileResult.Ok(hits)
    }

    companion object {
        const val SNAPSHOT_DIR = ".snapshots"
        const val MAX_READ_BYTES = 512_000L
        const val MAX_WRITE_CHARS = 200_000
    }
}

/** Blocks well-known secret shapes from being written into project files. */
object SecretScan {

    private val patterns: List<Pair<String, Regex>> = listOf(
        "OpenAI/OpenRouter-Key" to Regex("""sk-(or-)?[A-Za-z0-9_\-]{20,}"""),
        "NVIDIA-Key" to Regex("""nvapi-[A-Za-z0-9_\-]{20,}"""),
        "GitHub-Token" to Regex("""(ghp_|gho_|github_pat_)[A-Za-z0-9_\-]{20,}"""),
        "AWS-Key" to Regex("""AKIA[0-9A-Z]{16}"""),
        "Privater Schlüssel" to Regex("""-----BEGIN [A-Z ]*PRIVATE KEY-----"""),
        "Google-API-Key" to Regex("""AIza[0-9A-Za-z_\-]{30,}""")
    )

    /** Returns the label of the first matched secret shape, or null when clean. */
    fun findSecret(content: String): String? =
        patterns.firstOrNull { (_, regex) -> regex.containsMatchIn(content) }?.first
}
