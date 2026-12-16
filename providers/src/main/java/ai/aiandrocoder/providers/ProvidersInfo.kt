package ai.aiandrocoder.providers

/**
 * Provider adapters live in this module: the OpenAI-compatible client
 * ([OpenAiCompatibleClient]), the preset registry ([ProviderRegistry]) and
 * the routing orchestrator ([RoutingLlmClient]) with failover, round robin,
 * weighting, best-account selection, cooldown and circuit breaker.
 */
object ProvidersInfo {
    const val NVIDIA_NIM_BASE_URL: String = "https://integrate.api.nvidia.com/v1"
    const val OPENROUTER_BASE_URL: String = "https://openrouter.ai/api/v1"
    const val KILO_GATEWAY_BASE_URL: String = "https://ai-gateway.kilo.ai/api/v1"
}
