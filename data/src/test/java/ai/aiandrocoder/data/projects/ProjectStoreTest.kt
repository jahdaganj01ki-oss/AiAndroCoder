package ai.aiandrocoder.data.projects

import ai.aiandrocoder.core.llm.ChatMessage
import ai.aiandrocoder.core.llm.ChatRole
import ai.aiandrocoder.core.llm.ToolCall
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectStoreTest {

    @Test
    fun `create list and delete projects`() = runTest {
        val dir = Files.createTempDirectory("projectstore-test").toFile()
        val store = FileProjectStore(dir) { 42L }
        val record = store.createProject("TodoTest", "compose", "BALANCED")
        assertEquals("TodoTest", record.name)
        assertTrue(store.projectDir(record.id).exists())
        assertEquals(listOf(record.id), store.listProjects().map { it.id })
        store.deleteProject(record.id)
        assertTrue(store.listProjects().isEmpty())
        assertTrue(!store.projectDir(record.id).exists())
    }

    @Test
    fun `session roundtrips including tool calls`() = runTest {
        val dir = Files.createTempDirectory("projectstore-session").toFile()
        val store = FileProjectStore(dir) { 42L }
        val record = store.createProject("Chat", "compose", "BALANCED")
        val messages = listOf(
            ChatMessage(ChatRole.USER, "Baue eine App"),
            ChatMessage(ChatRole.ASSISTANT, "", toolCalls = listOf(ToolCall("c1", "write_file", "{}"))),
            ChatMessage(ChatRole.TOOL, "ok", toolCallId = "c1")
        )
        store.saveSession(record.id, messages)
        assertEquals(messages, store.loadSession(record.id))
        assertTrue(store.loadSession("unknown").isEmpty())
    }
}
