package ai.aiandrocoder.core.config

import ai.aiandrocoder.core.CoreInfo
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AppConfigTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun sampleConfig() = AppConfig(
        providers = listOf(
            ProviderConfig(
                id = "openrouter",
                kind = ProviderKind.OPENROUTER,
                displayName = "OpenRouter",
                baseUrl = "https://openrouter.ai/api/v1",
                accounts = listOf(
                    AccountConfig(id = "or-1", label = "Main", apiKeyRef = "secret-or-1"),
                    AccountConfig(id = "or-2", label = "Backup", apiKeyRef = "secret-or-2", weight = 50)
                ),
                strategyOverride = RoutingStrategy.ROUND_ROBIN
            )
        ),
        aliases = mapOf(
            ModelAlias.DEFAULT to AliasTarget("openrouter", "deepseek/deepseek-chat:free"),
            ModelAlias.CODER to AliasTarget("openrouter", "qwen/qwen3-coder:free", RoutingStrategy.BEST_ACCOUNT)
        )
    )

    @Test
    fun `config round-trips through json`() {
        val config = sampleConfig()
        val decoded = json.decodeFromString<AppConfig>(json.encodeToString(config))
        assertEquals(config, decoded)
        assertEquals(CoreInfo.CONFIG_SCHEMA_VERSION, decoded.schemaVersion)
    }

    @Test
    fun `serialized config never contains raw api keys`() {
        val encoded = json.encodeToString(sampleConfig())
        assertFalse(encoded.contains("sk-"))
        assertFalse(encoded.contains("apiKey\""))
    }

    @Test
    fun `effective strategy prefers alias over provider over global`() {
        val config = sampleConfig()
        val provider = config.provider("openrouter")!!
        assertEquals(RoutingStrategy.BEST_ACCOUNT, config.effectiveStrategy(ModelAlias.CODER, provider))
        assertEquals(RoutingStrategy.ROUND_ROBIN, config.effectiveStrategy(ModelAlias.DEFAULT, provider))
        val plain = config.copy(providers = listOf(provider.copy(strategyOverride = null)))
        assertEquals(RoutingStrategy.FAILOVER, plain.effectiveStrategy(ModelAlias.DEFAULT, plain.provider("openrouter")!!))
    }

    @Test
    fun `alias chain starts with requested alias and has no duplicates`() {
        val config = sampleConfig()
        assertEquals(
            listOf(ModelAlias.CODER, ModelAlias.DEFAULT, ModelAlias.SMART, ModelAlias.FAST),
            config.aliasChain(ModelAlias.CODER)
        )
        assertEquals(
            listOf(ModelAlias.DEFAULT, ModelAlias.SMART, ModelAlias.FAST),
            config.aliasChain(ModelAlias.DEFAULT)
        )
    }
}
