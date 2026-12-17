package ai.aiandrocoder.data.projects

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ZipImporterTest {

    private fun zipOf(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun `strips github top folder`() {
        val dir = Files.createTempDirectory("zipimport").toFile()
        val bytes = zipOf(
            mapOf(
                "david-app-abc123/README.md" to "# App",
                "david-app-abc123/src/Main.kt" to "fun main() {}"
            )
        )
        val result = ZipImporter.importZip(bytes, dir)
        assertEquals(2, result.fileCount)
        assertTrue(File(dir, "README.md").exists())
        assertTrue(File(dir, "src/Main.kt").exists())
    }

    @Test
    fun `rejects zip slip paths`() {
        val dir = Files.createTempDirectory("zipimport").toFile()
        val bytes = zipOf(mapOf("../evil.txt" to "x", "ok.txt" to "y"))
        try {
            ZipImporter.importZip(bytes, dir)
            fail("zip slip must be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("Unsicherer Pfad"))
        }
    }
}
