package ai.aicoder.providers

import io.ktor.client.HttpClient

/** NVIDIA NIM adapter. OpenAI-compatible; NIM-specific base URL is supplied by config. */
class NvidiaNimAdapter(
    id: String,
    baseUrl: String,
    apiKey: String,
    client: HttpClient,
) : OpenAICompatAdapter(id, baseUrl, apiKey, client)