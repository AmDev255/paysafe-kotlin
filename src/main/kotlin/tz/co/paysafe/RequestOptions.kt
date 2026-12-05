package tz.co.paysafe

import java.time.Duration
import java.util.UUID

/** Per-call options. */
public data class RequestOptions(
    /** Required for payments, refunds and transfers; generated when omitted. */
    val idempotencyKey: String? = null,
    /** Your own correlation id, 8 to 64 characters of A-Z a-z 0-9 . _ - */
    val requestId: String? = null,
    /** Per-attempt timeout for this call. */
    val timeout: Duration? = null,
    /** Retries after the first attempt for this call only. */
    val maxRetries: Int? = null,
    /** Extra headers. Authorization, Host and framing headers cannot be set. */
    val headers: Map<String, String> = emptyMap(),
) {
    init {
        idempotencyKey?.let(Validate::idempotencyKey)
        requestId?.let(Validate::requestId)
        if (maxRetries != null && maxRetries < 0) throw InvalidRequestException("maxRetries must be zero or more")
        if (timeout != null && (timeout.isZero || timeout.isNegative)) throw InvalidRequestException("timeout must be positive")
        Validate.headers(headers)
    }

    internal fun withGeneratedKeyIfMissing(): RequestOptions =
        if (idempotencyKey != null) this else copy(idempotencyKey = UUID.randomUUID().toString())

    public companion object {
        public fun idempotencyKey(key: String): RequestOptions = RequestOptions(idempotencyKey = key)

        internal fun orDefault(options: RequestOptions?): RequestOptions = options ?: RequestOptions()

        internal fun withKey(options: RequestOptions?): RequestOptions = orDefault(options).withGeneratedKeyIfMissing()
    }
}

/** One HTTP attempt. Never contains the key or any body. `status` is null when no response arrived. */
public data class LogRecord(
    val method: String,
    val path: String,
    val status: Int?,
    val attempt: Int,
    val duration: Duration,
    val requestId: String?,
    val error: String?,
)

/** Options for the waitForTerminal helpers. */
public data class WaitOptions(
    /** Time between polls (minimum 500 ms). */
    val interval: Duration? = null,
    /** Give up after this much waiting. */
    val timeout: Duration? = null,
    /** Called with the status whenever it changes. */
    val onUpdate: ((String) -> Unit)? = null,
    /** Return true to stop early. */
    val shouldStop: (() -> Boolean)? = null,
)
