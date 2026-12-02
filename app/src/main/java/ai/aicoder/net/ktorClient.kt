package ai.aicoder.net

import ai.aicoder.core.AppLog
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import okhttp3.CertificatePinner

/**
 * Builds the shared Ktor client (OkHttp engine). TLS is strict: cleartext is
 * disabled at the manifest level and the default truststore is used. Optional
 * per-provider certificate pinning is applied when [pinnedHosts] is non-empty
 * (see [TlsConfig] for the pin map; empty by default = pinning off).
 */
object HttpClientFactory {

    fun create(pinnedHosts: List<String> = emptyList()): HttpClient {
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
        }
        val pinner = TlsConfig.pinnerFor(pinnedHosts)
        return HttpClient(OkHttp) {
            install(ContentNegotiation) { json(json) }
            install(HttpTimeout) {
                requestTimeoutMillis = 120_000
                connectTimeoutMillis = 30_000
                socketTimeoutMillis = 120_000
            }
            install(io.ktor.client.plugins.logging.Logging) {
                logger = object : Logger {
                    override fun log(message: String) = AppLog.d(message)
                }
                level = LogLevel.INFO
            }
            engine {
                config {
                    followRedirects(true)
                    if (pinner != null) {
                        certificatePinner(pinner)
                    }
                }
            }
        }
    }
}