package ai.aicoder.core

/** Coarse error classification that drives retry / failover / disable decisions. */
enum class ErrorKind {
    RATE_LIMIT,
    SERVER,
    TIMEOUT,
    CLIENT,
    AUTH,
    NETWORK,
    UNKNOWN,
}

/** Structured provider error carrying the classification and HTTP status (if any). */
class ProviderException(
    val kind: ErrorKind,
    message: String,
    val httpStatus: Int? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

object ErrorClassification {

    /** Classify an HTTP status code. */
    fun fromHttpStatus(status: Int): ErrorKind = when (status) {
        429 -> ErrorKind.RATE_LIMIT
        in 500..599 -> ErrorKind.SERVER
        401, 403 -> ErrorKind.AUTH
        in 400..499 -> ErrorKind.CLIENT
        else -> ErrorKind.UNKNOWN
    }

    /** Retryable = transient; candidate for failover to another account/provider. */
    fun isRetryable(kind: ErrorKind): Boolean = when (kind) {
        ErrorKind.RATE_LIMIT,
        ErrorKind.SERVER,
        ErrorKind.TIMEOUT,
        ErrorKind.NETWORK,
        -> true

        ErrorKind.CLIENT,
        ErrorKind.AUTH,
        ErrorKind.UNKNOWN,
        -> false
    }

    /** A 4xx (client/auth) means the account/key is bad -> deactivate it. */
    fun shouldDisableAccount(kind: ErrorKind): Boolean = when (kind) {
        ErrorKind.CLIENT, ErrorKind.AUTH -> true
        else -> false
    }
}