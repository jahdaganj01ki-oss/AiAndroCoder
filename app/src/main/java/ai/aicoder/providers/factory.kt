package ai.aicoder.providers

import ai.aicoder.core.ProviderConfig
import ai.aicoder.core.ProviderType
import io.ktor.client.HttpClient

/** Creates a [ProviderAdapter] for a provider config + API key. */
object ProviderFactory {

    fun create(config: ProviderConfig, apiKey: String, client: HttpClient): ProviderAdapter =
        when (config.type) {
            ProviderType.NVIDIA_NIM ->
                NvidiaNimAdapter(config.id, config.baseUrl, apiKey, client)

            ProviderType.OPENROUTER ->
                OpenRouterAdapter(config.id, config.baseUrl, apiKey, client)

            ProviderType.KILO_GATEWAY ->
                KiloGatewayAdapter(config.id, config.baseUrl, apiKey, client)

            ProviderType.OPENAI_COMPAT ->
                OpenAICompatAdapter(config.id, config.baseUrl, apiKey, client)
        }
}