package ai.aicoder.providers

import ai.aicoder.core.AppLog

/** A cached model list entry for a provider. */
data class ModelCacheEntry(
    val models: List<String>,
    val fetchedAtMillis: Long,
)

/**
 * Discovers models via OpenAI-compatible GET /models, with an in-memory cache
 * (TTL) and optional manual overrides/fallbacks when discovery fails.
 */
class ModelDiscovery(
    private val ttlMillis: Long = 5 * 60 * 1000L,
) {

    private val cache = LinkedHashMap<String, ModelCacheEntry>()
    private val overrides = HashMap<String, List<String>>()

    /** Provide a manual model list that takes precedence over discovery. */
    fun setOverride(providerId: String, models: List<String>) {
        overrides[providerId] = models
    }

    fun clearOverride(providerId: String) {
        overrides.remove(providerId)
    }

    suspend fun models(providerId: String, adapter: ProviderAdapter, forceRefresh: Boolean = false): List<String> {
        overrides[providerId]?.let { return it }
        val now = System.currentTimeMillis()
        val cached = cache[providerId]
        if (!forceRefresh && cached != null && now - cached.fetchedAtMillis < ttlMillis) {
            return cached.models
        }
        return try {
            val fetched = adapter.listModels()
            cache[providerId] = ModelCacheEntry(fetched, now)
            fetched
        } catch (t: Throwable) {
            AppLog.w("Model discovery failed for $providerId", t)
            cached?.models ?: emptyList()
        }
    }

    fun invalidate(providerId: String) {
        cache.remove(providerId)
    }
}