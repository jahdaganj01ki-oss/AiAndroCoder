package ai.aiandrocoder.agent

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectFilesTest {

    private fun tempFiles(): ProjectFiles {
        val dir = Files.createTempDirectory("projectfiles-test").toFile()
        return ProjectFiles(dir)
    }

    @Test
    fun `sandbox rejects escapes`() {
        val files = tempFiles()
        assertNull(files.resolve("../outside.txt"))
        assertNull(files.resolve("a/../../outside.txt"))
        assertNull(files.resolve(""))
        assertTrue(files.resolve("app/Main.kt") != null)
        val result = files.write("../evil.txt", "x")
        assertTrue(result is FileResult.Error)
    }

    @Test
    fun `write read and list roundtrip`() {
        val files = tempFiles()
        assertTrue(files.write("app/Main.kt", "fun main() {}") is FileResult.Ok)
        val read = files.read("app/Main.kt")
        assertTrue(read is FileResult.Ok && read.value == "fun main() {}")
        assertEquals(listOf("app/Main.kt"), files.listFiles())
    }

    @Test
    fun `edit requires unique occurrence`() {
        val files = tempFiles()
        files.write("a.txt", "eins zwei eins")
        val ambiguous = files.edit("a.txt", "eins", "drei")
        assertTrue(ambiguous is FileResult.Error)
        val unique = files.edit("a.txt", "zwei", "vier")
        assertTrue(unique is FileResult.Ok)
        val read = files.read("a.txt") as FileResult.Ok
        assertEquals("eins vier eins", read.value)
    }

    @Test
    fun `secret scan blocks api keys`() {
        val files = tempFiles()
        // Built at runtime so the CI secret scan does not flag this fixture.
        val fakeKey = listOf("s", "k", "-").joinToString("") + "1234567890abcdefghijklmnopqrst"
        val result = files.write("Config.kt", "val key = \"$fakeKey\"")
        assertTrue(result is FileResult.Error)
        assertTrue(files.listFiles().isEmpty())
    }

    @Test
    fun `search finds lines with numbers`() {
        val files = tempFiles()
        files.write("a.txt", "Hallo Welt\nZweite Zeile\nHallo nochmal")
        val hits = (files.search("hallo") as FileResult.Ok).value
        assertEquals(2, hits.size)
        assertTrue(hits[0].startsWith("a.txt:1:"))
        assertTrue(hits[1].startsWith("a.txt:3:"))
    }

    @Test
    fun `snapshot restore brings back exact state`() {
        val files = tempFiles()
        val snapshots = SnapshotManager(files) { 1000L }
        files.write("keep.txt", "alt")
        files.write("gone.txt", "wird gelöscht")
        snapshots.createSnapshot("test")
        files.write("keep.txt", "neu")
        files.write("created.txt", "vom Lauf")
        files.resolve("gone.txt")?.delete()
        assertTrue(snapshots.restoreLatest())
        assertEquals("alt", (files.read("keep.txt") as FileResult.Ok).value)
        assertEquals("wird gelöscht", (files.read("gone.txt") as FileResult.Ok).value)
        assertTrue(files.read("created.txt") is FileResult.Error)
    }

    @Test
    fun `line diff marks additions and removals`() {
        val diff = LineDiff.diff("a\nb\nc", "a\nx\nc\nd")
        val added = diff.filter { it.kind == DiffKind.ADDED }.map { it.text }
        val removed = diff.filter { it.kind == DiffKind.REMOVED }.map { it.text }
        assertEquals(listOf("x", "d"), added)
        assertEquals(listOf("b"), removed)
        assertEquals("+2 / -1 Zeilen", LineDiff.summary(diff))
    }
}
