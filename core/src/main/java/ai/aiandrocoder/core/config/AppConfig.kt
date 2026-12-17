package ai.aiandrocoder.core.config

import ai.aiandrocoder.core.CoreInfo
import kotlinx.serialization.Serializable

/**
 * Versioned application configuration.
 *
 * The schema version travels with the data so later releases can migrate old
 * configurations instead of breaking them. API keys are never stored in this
 * model: accounts only carry a reference ([AccountConfig.apiKeyRef]) to a
 * secret held by the encrypted secret store.
 */
@Serializable
data class AppConfig(
    val schemaVersion: Int = CoreInfo.CONFIG_SCHEMA_VERSION,
    val providers: List<ProviderConfig> = emptyList(),
    val aliases: Map<ModelAlias, AliasTarget> = emptyMap(),
    val aliasFallbackChain: List<ModelAlias> = listOf(ModelAlias.DEFAULT, ModelAlias.SMART, ModelAlias.FAST),
    val routing: RoutingSettings = RoutingSettings(),
    /** GitHub login of the connected account; the token lives in the secret store. */
    val githubLogin: String? = null,
    /** Client ID of the user's GitHub OAuth app for the device flow (not a secret). */
    val githubClientId: String = ""
) {
    fun provider(id: String): ProviderConfig? = providers.firstOrNull { it.id == id }

    /** Effective strategy: alias override wins over provider override wins over global. */
    fun effectiveStrategy(alias: ModelAlias, provider: ProviderConfig): RoutingStrategy =
        aliases[alias]?.strategyOverride ?: provider.strategyOverride ?: routing.globalStrategy

    /** Aliases to try for [alias]: itself first, then the fallback chain without duplicates. */
    fun aliasChain(alias: ModelAlias): List<ModelAlias> =
        (listOf(alias) + aliasFallbackChain).distinct()
}

@Serializable
enum class ProviderKind {
    NVIDIA_NIM,
    OPENROUTER,
    KILO_GATEWAY,
    GENERIC_OPENAI
}

@Serializable
data class ProviderConfig(
    val id: String,
    val kind: ProviderKind,
    val displayName: String,
    val baseUrl: String,
    val accounts: List<AccountConfig> = emptyList(),
    val strategyOverride: RoutingStrategy? = null,
    val manualAccountId: String? = null
) {
    fun account(id: String): AccountConfig? = accounts.firstOrNull { it.id == id }
    fun enabledAccounts(): List<AccountConfig> = accounts.filter { it.enabled }
}

@Serializable
data class AccountConfig(
    val id: String,
    val label: String,
    /** Reference to the encrypted secret store entry; never the raw key. */
    val apiKeyRef: String,
    val weight: Int = DEFAULT_WEIGHT,
    val enabled: Boolean = true
) {
    companion object {
        const val DEFAULT_WEIGHT: Int = 100
    }
}

@Serializable
enum class ModelAlias {
    DEFAULT,
    FAST,
    SMART,
    CODER,
    REVIEWER
}

@Serializable
data class AliasTarget(
    val providerId: String,
    val modelId: String,
    val strategyOverride: RoutingStrategy? = null
)

@Serializable
enum class RoutingStrategy {
    MANUAL,
    FAILOVER,
    ROUND_ROBIN,
    WEIGHTED,
    BEST_ACCOUNT
}

@Serializable
data class RoutingSettings(
    val globalStrategy: RoutingStrategy = RoutingStrategy.FAILOVER,
    val cooldownMinutes: Long = 5,
    val circuitBreakerThreshold: Int = 3,
    val circuitBreakerMinutes: Long = 10,
    val retriesPerAccount: Int = 1,
    val backoffBaseMs: Long = 500,
    val backoffMaxMs: Long = 8_000
)
