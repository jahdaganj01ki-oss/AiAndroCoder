package ai.aicoder.providers

import io.ktor.client.HttpClient

/**
 * OpenRouter adapter. Adds the recommended attribution headers; otherwise the
 * wire protocol is plain OpenAI-compatible.
 */
class OpenRouterAdapter(
    id: String,
    baseUrl: String,
    apiKey: String,
    client: HttpClient,
    referer: String = "https://github.com/AiAndroCoder",
    title: String = "AiAndroCoder",
) : OpenAICompatAdapter(
    id,
    baseUrl,
    apiKey,
    client,
    extraHeaders = mapOf("HTTP-Referer" to referer, "X-Title" to title),
)