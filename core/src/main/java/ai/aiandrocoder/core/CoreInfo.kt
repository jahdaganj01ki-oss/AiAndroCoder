package ai.aiandrocoder.core

/**
 * Central constants of the core module.
 *
 * The configuration schema is versioned from day one so later changes can be
 * migrated instead of breaking existing user configurations.
 */
object CoreInfo {
    const val CONFIG_SCHEMA_VERSION: Int = 1
    const val DEFAULT_TOKEN_BUDGET: Int = 128_000
    const val DEFAULT_MAX_AGENT_ITERATIONS: Int = 25
    const val DEFAULT_AGENT_TIMEOUT_SECONDS: Long = 300
    const val DEFAULT_FIX_LOOP_ROUNDS: Int = 3
}
