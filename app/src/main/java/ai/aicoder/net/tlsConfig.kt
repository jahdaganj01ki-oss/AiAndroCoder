package ai.aicoder.net

import okhttp3.CertificatePinner

/**
 * TLS configuration. The default truststore is used and cleartext is disabled
 * app-wide. Certificate pinning is opt-in per provider: [pins] maps a host to a
 * list of `sha256/...` pins. When empty (default) no pinning is applied.
 */
object TlsConfig {

    private val pins: Map<String, List<String>> = emptyMap()

    /** Returns a [CertificatePinner] for the given hosts, or null when disabled. */
    fun pinnerFor(hosts: List<String>): CertificatePinner? {
        val relevant = hosts.filter { pins.containsKey(it) }
        if (relevant.isEmpty()) return null
        val builder = CertificatePinner.Builder()
        relevant.forEach { host ->
            pins[host]?.forEach { pin -> builder.add(host, pin) }
        }
        return builder.build()
    }
}