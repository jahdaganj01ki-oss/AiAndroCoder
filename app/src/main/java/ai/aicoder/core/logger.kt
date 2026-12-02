package ai.aicoder.core

import android.util.Log

/**
 * Thin logging facade that guarantees secrets never reach the log. Any value
 * that looks like an API key or Authorization header is redacted before output.
 */
object AppLog {

    private const val TAG = "AiCoder"

    private val BEARER = Regex("(?i)(authorization\\s*[:=]\\s*)?bearer\\s+[A-Za-z0-9._\\-]+")
    private val API_KEY = Regex("(?i)(api[-_]?key\\s*[:=]\\s*)[A-Za-z0-9._\\-]+")
    private val SK = Regex("sk-[A-Za-z0-9]{6,}")

    fun redact(input: String): String = input
        .replace(BEARER, "$1bearer ***")
        .replace(API_KEY, "$1***")
        .replace(SK, "sk-***")

    fun d(message: String) {
        Log.d(TAG, redact(message))
    }

    fun i(message: String) {
        Log.i(TAG, redact(message))
    }

    fun w(message: String, t: Throwable? = null) {
        Log.w(TAG, redact(message), t)
    }

    fun e(message: String, t: Throwable? = null) {
        Log.e(TAG, redact(message), t)
    }
}