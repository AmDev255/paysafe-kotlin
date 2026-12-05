package tz.co.paysafe

import kotlinx.serialization.json.JsonObject
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** The X-RateLimit-* headers of a response. */
public data class RateLimit(val limit: Long?, val remaining: Long?, val reset: Long?) {
    internal companion object {
        fun fromHeaders(headers: Map<String, String>): RateLimit? {
            val limit = headers["x-ratelimit-limit"]
            val remaining = headers["x-ratelimit-remaining"]
            val reset = headers["x-ratelimit-reset"]
            if (limit == null && remaining == null && reset == null) return null
            return RateLimit(limit?.trim()?.toLongOrNull(), remaining?.trim()?.toLongOrNull(), reset?.trim()?.toLongOrNull())
        }
    }
}

/** The raw outcome of a request. Every model carries the one it came from in `lastResponse`. */
public class ApiResponse(
    public val status: Int,
    /** Lower-cased header names. */
    public val headers: Map<String, String>,
    public val body: ByteArray,
    public val idempotencyKey: String?,
) {
    public val requestId: String? get() = headers["x-request-id"]
    public val rateLimit: RateLimit? get() = RateLimit.fromHeaders(headers)
    public val idempotentReplayed: Boolean get() = headers["idempotent-replayed"] == "true"

    public fun bodyAsString(): String = body.toString(Charsets.UTF_8)

    /** Seconds from Retry-After, or null when absent. */
    public val retryAfter: Int?
        get() {
            val value = headers["retry-after"]?.trim() ?: return null
            value.toIntOrNull()?.let { return it }
            return try {
                val at = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond()
                maxOf(0L, at - System.currentTimeMillis() / 1000).toInt()
            } catch (e: DateTimeParseException) {
                null
            }
        }

    internal fun jsonObject(): JsonObject? = if (body.isEmpty()) null else Json.parseObjectOrNull(bodyAsString())
}
