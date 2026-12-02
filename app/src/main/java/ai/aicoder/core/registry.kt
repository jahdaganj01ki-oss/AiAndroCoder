package ai.aicoder.core

import ai.aicoder.data.KeyStore
import ai.aicoder.net.HttpClientFactory
import ai.aicoder.providers.OpenAICompatAdapter
import ai.aicoder.providers.ProviderAdapter
import ai.aicoder.providers.ProviderFactory
import io.ktor.client.HttpClient

/**
 * Builds and caches [ProviderAdapter] instances from provider configs + API keys.
 * A separate Ktor client is kept per distinct pinned-host configuration.
 */
class ProviderRegistry(private val keyStore: KeyStore) {

    private val clients = HashMap<String, HttpClient>()
    private val adapters = HashMap<String, ProviderAdapter>()

    private fun clientFor(provider: ProviderConfig): HttpClient {
        val cacheKey = provider.pinnedHosts.joinToString(",")
        return clients.getOrPut(cacheKey) {
            HttpClientFactory.create(provider.pinnedHosts)
        }
    }

    fun adapterFor(provider: ProviderConfig, apiKey: String): ProviderAdapter {
        val cacheKey = provider.id + ":" + apiKey.hashCode()
        return adapters.getOrPut(cacheKey) {
            ProviderFactory.create(provider, apiKey, clientFor(provider))
        }
    }

    /** Adapter for the provider's first account that has a stored key, or null. */
    fun firstAvailable(provider: ProviderConfig): Pair<ProviderAdapter, AccountConfig>? {
        provider.accounts.forEach { account ->
            keyStore.getKey(account.id)?.let { key ->
                return adapterFor(provider, key) to account
            }
        }
        return null
    }
}