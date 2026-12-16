package ai.aiandrocoder.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreInfoTest {

    @Test
    fun `config schema version starts at 1`() {
        assertEquals(1, CoreInfo.CONFIG_SCHEMA_VERSION)
    }

    @Test
    fun `agent defaults match the specification`() {
        assertEquals(128_000, CoreInfo.DEFAULT_TOKEN_BUDGET)
        assertEquals(25, CoreInfo.DEFAULT_MAX_AGENT_ITERATIONS)
        assertEquals(300L, CoreInfo.DEFAULT_AGENT_TIMEOUT_SECONDS)
        assertTrue(CoreInfo.DEFAULT_FIX_LOOP_ROUNDS >= 1)
    }
}
