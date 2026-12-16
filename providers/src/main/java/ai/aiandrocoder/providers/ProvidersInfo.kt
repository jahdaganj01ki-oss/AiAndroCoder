package ai.aiandrocoder.providers

/**
 * Provider adapters live in this module. M1 adds the OpenAI-compatible
 * client and the provider registry (NVIDIA NIM, OpenRouter, Kilo Gateway,
 * generic OpenAI-compatible endpoints).
 */
object ProvidersInfo {
    const val NVIDIA_NIM_BASE_URL: String = "https://integrate.api.nvidia.com/v1"
    const val OPENROUTER_BASE_URL: String = "https://openrouter.ai/api/v1"
    const val KILO_GATEWAY_BASE_URL: String = "https://api.kilo.ai/v1"
}
