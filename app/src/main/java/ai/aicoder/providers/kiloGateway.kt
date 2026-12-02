package ai.aicoder.providers

import io.ktor.client.HttpClient

/** Kilo Gateway adapter. OpenAI-compatible; base URL supplied by config. */
class KiloGatewayAdapter(
    id: String,
    baseUrl: String,
    apiKey: String,
    client: HttpClient,
) : OpenAICompatAdapter(id, baseUrl, apiKey, client)