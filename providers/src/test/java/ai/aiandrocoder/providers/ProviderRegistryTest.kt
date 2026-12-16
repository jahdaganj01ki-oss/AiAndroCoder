package ai.aiandrocoder.providers

import ai.aiandrocoder.core.config.ProviderKind
import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderRegistryTest {

    @Test
    fun `preset base urls match the providers' documented endpoints`() {
        assertEquals(
            "https://integrate.api.nvidia.com/v1",
            ProviderRegistry.preset(ProviderKind.NVIDIA_NIM).baseUrl
        )
        assertEquals(
            "https://openrouter.ai/api/v1",
            ProviderRegistry.preset(ProviderKind.OPENROUTER).baseUrl
        )
        // Kilo docs: all gateway endpoints use https://ai-gateway.kilo.ai/api/v1
        assertEquals(
            "https://ai-gateway.kilo.ai/api/v1",
            ProviderRegistry.preset(ProviderKind.KILO_GATEWAY).baseUrl
        )
    }
}
