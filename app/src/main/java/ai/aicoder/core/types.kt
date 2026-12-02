package ai.aicoder.core

import kotlinx.serialization.Serializable

/** Supported provider backends. All are OpenAI-compatible HTTP adapters. */
@Serializable
enum class ProviderType {
    NVIDIA_NIM,
    OPENROUTER,
    KILO_GATEWAY,
    OPENAI_COMPAT,
}

/** Account pooling / distribution strategy. */
@Serializable
enum class RoutingStrategy {
    FAILOVER,
    ROUND_ROBIN,
    LEAST_USED,
}

/** Session execution mode. Plan is the global default. */
@Serializable
enum class AgentMode {
    PLAN,
    BUILD,
}

/** Lifecycle state of a single plan step. */
@Serializable
enum class StepStatus {
    OPEN,
    ACTIVE,
    DONE,
    FAILED,
}

/** A single API-key account belonging to a provider. The key itself lives in the Keystore. */
@Serializable
data class AccountConfig(
    val id: String,
    val label: String = id,
    val weight: Int = 100,
    val costLimit: Double = 0.0,
    val enabled: Boolean = true,
)

/** Provider registry entry: base URL + auth type + account pool. */
@Serializable
data class ProviderConfig(
    val id: String,
    val type: ProviderType,
    val label: String = id,
    val baseUrl: String,
    val accounts: List<AccountConfig> = emptyList(),
    val certPinning: Boolean = false,
    val pinnedHosts: List<String> = emptyList(),
)

/** Model alias binding a friendly name to a provider + model id. */
@Serializable
data class ModelAlias(
    val providerId: String,
    val model: String,
)

/** Routing / fallback configuration. */
@Serializable
data class RoutingConfig(
    val strategy: RoutingStrategy = RoutingStrategy.FAILOVER,
    val fallbackChain: List<String> = listOf("default"),
)

/** Agent loop limits and context budget. */
@Serializable
data class AgentConfig(
    val maxIterations: Int = 25,
    val hardTimeoutSeconds: Int = 300,
    val contextTokenBudget: Int = 128_000,
    val maxFileBytes: Long = 1_048_576,
)

/** Root configuration document (schema-versioned, migrated on load). */
@Serializable
data class AppConfig(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val defaultMode: AgentMode = AgentMode.PLAN,
    val routing: RoutingConfig = RoutingConfig(),
    val aliases: Map<String, ModelAlias> = emptyMap(),
    val providers: List<ProviderConfig> = emptyList(),
    val agent: AgentConfig = AgentConfig(),
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}