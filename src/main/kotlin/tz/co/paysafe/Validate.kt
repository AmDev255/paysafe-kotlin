package tz.co.paysafe

import java.net.URI
import java.net.URISyntaxException

internal object Validate {
    const val MAX_BODY_BYTES = 65536
    const val MAX_METADATA_BYTES = 8192

    private val id = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val headerName = Regex("^[A-Za-z0-9-]{1,100}$")
    private val requestId = Regex("^[A-Za-z0-9._-]{8,64}$")
    private val phone = Regex("^\\+255[0-9]{9}$")
    private val queryKey = Regex("^[A-Za-z0-9_]{1,40}$")
    private val dateTime = Regex("^\\d{4}-\\d{2}-\\d{2}(T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?(Z|[+-]\\d{2}:\\d{2}))?$")
    private val protectedHeaders = setOf("authorization", "host", "content-length", "transfer-encoding", "connection")
    private val loopback = setOf("localhost", "127.0.0.1", "::1", "[::1]", "host.docker.internal")

    fun hasControl(
        s: String,
        allowTab: Boolean,
    ): Boolean = s.any { c -> c == '\u007F' || (c < ' ' && !(allowTab && c == '\t')) }

    fun idempotencyKey(key: String) {
        if (key.length !in 1..255 || key.any { it < ' ' || it > '~' }) {
            throw InvalidRequestException("Idempotency-Key must be 1 to 255 printable ASCII characters")
        }
    }

    fun requestId(value: String) {
        if (!requestId.matches(value)) throw InvalidRequestException("X-Request-ID must be 8 to 64 characters of A-Z a-z 0-9 . _ -")
    }

    /** Identifiers go into URL paths; anything outside the id alphabet is rejected. */
    fun id(
        value: String,
        name: String = "id",
    ): String {
        if (!id.matches(value)) throw InvalidRequestException("$name must be 1 to 64 characters of A-Z a-z 0-9 _ -", name)
        return value
    }

    fun headers(headers: Map<String, String>) {
        for ((name, value) in headers) {
            if (!headerName.matches(name)) throw InvalidRequestException("Header names may only contain letters, digits and dashes")
            if (name.lowercase() in protectedHeaders) throw InvalidRequestException("The $name header cannot be overridden")
            if (value.length > 4096 || hasControl(value, true)) throw InvalidRequestException("Header $name has an invalid value")
        }
    }

    fun required(
        value: Any?,
        field: String,
    ) {
        if (value == null || (value is String && value.isEmpty())) throw InvalidRequestException("$field is required", field)
    }

    fun phone(
        value: String?,
        field: String,
    ) {
        if (value == null || !phone.matches(value)) {
            throw InvalidRequestException(
                "$field must be an E.164 Tanzanian number (+255 followed by nine digits)",
                field,
            )
        }
    }

    fun amount(
        value: Long?,
        min: Long,
        max: Long,
        field: String,
    ) {
        if (value == null || value < min || value > max) {
            throw InvalidRequestException(
                "$field must be an integer between $min and $max",
                field,
            )
        }
    }

    fun optionalAmount(
        value: Long?,
        min: Long,
        max: Long,
        field: String,
    ) {
        if (value != null) amount(value, min, max, field)
    }

    fun enum(
        value: String?,
        field: String,
        allowed: List<String>,
    ) {
        if (value != null && value !in allowed) throw InvalidRequestException("$field must be one of ${allowed.joinToString(", ")}", field)
    }

    fun string(
        value: String?,
        field: String,
        min: Int,
        max: Int,
    ) {
        if (value == null) return
        val n = value.codePointCount(0, value.length)
        if (n < min || n > max || hasControl(value, true)) {
            throw InvalidRequestException(
                "$field must be a string of $min to $max characters",
                field,
            )
        }
    }

    fun metadata(
        value: Map<String, Any?>?,
        field: String = "metadata",
    ) {
        if (value == null) return
        val encoded =
            Json.json.encodeToString(
                kotlinx.serialization.json.JsonObject.serializer(),
                Json.fromPlain(value) as kotlinx.serialization.json.JsonObject,
            )
        if (encoded.toByteArray(Charsets.UTF_8).size > MAX_METADATA_BYTES) {
            throw InvalidRequestException("$field must encode to at most $MAX_METADATA_BYTES bytes of JSON", field)
        }
    }

    fun isLoopback(host: String?): Boolean = host != null && host.lowercase() in loopback

    fun url(
        value: String?,
        field: String,
        maxLength: Int,
    ) {
        if (value == null) return
        if (value.length > maxLength || value.any { it.isWhitespace() } || hasControl(value, false)) {
            throw InvalidRequestException("$field must be a URL of at most $maxLength characters", field)
        }
        val uri =
            try {
                URI(value)
            } catch (e: URISyntaxException) {
                throw InvalidRequestException("$field must be an absolute URL", field)
            }
        if (uri.scheme == null || uri.host == null) throw InvalidRequestException("$field must be an absolute URL", field)
        val scheme = uri.scheme.lowercase()
        if (scheme != "https" && !(scheme == "http" && isLoopback(uri.host))) throw InvalidRequestException("$field must use https", field)
    }

    fun limit(limit: Int?) {
        if (limit != null && limit !in 1..100) throw InvalidRequestException("limit must be an integer between 1 and 100", "limit")
    }

    fun cursor(cursor: String?) {
        if (cursor == null) return
        if (cursor.isEmpty() || cursor.length > 200 || cursor.any { it < '!' || it > '~' }) {
            throw InvalidRequestException("cursor must be an opaque value returned by a previous list call", "cursor")
        }
    }

    fun queryValue(
        key: String,
        value: String,
    ) {
        if (!queryKey.matches(key)) throw InvalidRequestException("Query parameter names must be alphanumeric")
        if (value.length > 500 || hasControl(value, false)) throw InvalidRequestException("$key has an invalid value", key)
    }

    fun bodySize(body: ByteArray) {
        if (body.size > MAX_BODY_BYTES) throw InvalidRequestException("Request body exceeds the $MAX_BODY_BYTES byte limit")
    }

    fun dateString(
        value: String?,
        field: String,
    ) {
        if (value != null && !dateTime.matches(value)) {
            throw InvalidRequestException(
                "$field must be an RFC 3339 timestamp or a YYYY-MM-DD date",
                field,
            )
        }
    }
}
