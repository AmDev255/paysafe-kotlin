package tz.co.paysafe

/** Base class for every exception raised by this SDK. */
public open class PaySafeException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

public class ConfigurationException(message: String) : PaySafeException(message)

/** Raised before any network call when the request fails local validation. */
public class InvalidRequestException(message: String, public val param: String? = null) : PaySafeException(message)

/** No HTTP response was received (DNS, TLS, socket errors). */
public open class ApiConnectionException(message: String, cause: Throwable? = null) : PaySafeException(message, cause)

public class ApiTimeoutException(message: String, cause: Throwable? = null) : ApiConnectionException(message, cause)

/** The response body exceeded the SDK's size limit. Never retried. */
public class ResponseTooLargeException : ApiConnectionException("Response body exceeds the 16 MB limit")

public class PollingTimeoutException(message: String, public val lastSeen: Any?) : PaySafeException(message)

public class SignatureVerificationException(public val reason: String, message: String) : PaySafeException(message) {
    public companion object {
        public const val MISSING_HEADER: String = "missing_header"
        public const val MALFORMED_HEADER: String = "malformed_header"
        public const val TIMESTAMP_OUTSIDE_TOLERANCE: String = "timestamp_outside_tolerance"
        public const val SIGNATURE_MISMATCH: String = "signature_mismatch"
        public const val INVALID_PAYLOAD: String = "invalid_payload"
    }
}

/** Any non-2xx response from the API. Subclasses exist for every documented error code. */
public open class ApiException(
    public val status: Int,
    public val code: String,
    message: String,
    public val requestId: String?,
    public val param: String? = null,
    public val details: Map<String, Any?>? = null,
    public val docUrl: String? = null,
    public val headers: Map<String, String> = emptyMap(),
    public val retryAfter: Int? = null,
    public val rateLimit: RateLimit? = null,
) : PaySafeException(message) {
    /** Whether the documented retry policy allows retrying with the same idempotency key. */
    public val isRetryable: Boolean
        get() = status == 429 || status == 503 || code == "idempotency_in_progress" || (status >= 500 && code != "provider_error")

    override fun toString(): String = "$code ($status) $message [${requestId ?: "no request id"}]"
}

public class ValidationException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ApiException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit)

public class AuthenticationException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ApiException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit)

public class PermissionException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ApiException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit) {
    public val isIpNotAllowed: Boolean get() = details?.get("code").let { it == "ip_not_allowed" || it == "ip_allowlist_empty" }
    public val observedIp: String? get() = details?.get("ip") as? String
}

public class FeatureDisabledException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ApiException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit)

public class NotFoundException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ApiException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit)

public class InsufficientFundsException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ApiException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit) {
    public val available: Long? get() = (details?.get("available") as? Number)?.toLong()
    public val requested: Long? get() = (details?.get("requested") as? Number)?.toLong()
}

public open class ConflictException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ApiException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit)

public class IdempotencyConflictException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ConflictException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit)

public class IdempotencyInProgressException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ConflictException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit)

public class InvalidStateException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ConflictException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit)

public class RateLimitException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ApiException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit) {
    public val scope: String? get() = details?.get("scope") as? String
}

public class ProviderException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ApiException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit)

public class ProviderUnavailableException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ApiException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit)

public class ServiceUnavailableException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ApiException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit)

public class InternalException(status: Int, code: String, message: String, requestId: String?, param: String?, details: Map<String, Any?>?, docUrl: String?, headers: Map<String, String>, retryAfter: Int?, rateLimit: RateLimit?) :
    ApiException(status, code, message, requestId, param, details, docUrl, headers, retryAfter, rateLimit)

internal object ErrorMapper {
    private val byCode: Map<
        String,
        (
            Int,
            String,
            String,
            String?,
            String?,
            Map<String, Any?>?,
            String?,
            Map<String, String>,
            Int?,
            RateLimit?,
        ) -> ApiException,
        > =
        mapOf(
            "validation_error" to ::ValidationException,
            "authentication_error" to ::AuthenticationException,
            "permission_error" to ::PermissionException,
            "feature_disabled" to ::FeatureDisabledException,
            "not_found" to ::NotFoundException,
            "insufficient_funds" to ::InsufficientFundsException,
            "conflict" to ::ConflictException,
            "idempotency_conflict" to ::IdempotencyConflictException,
            "idempotency_in_progress" to ::IdempotencyInProgressException,
            "invalid_state" to ::InvalidStateException,
            "rate_limited" to ::RateLimitException,
            "provider_error" to ::ProviderException,
            "provider_unavailable" to ::ProviderUnavailableException,
            "service_unavailable" to ::ServiceUnavailableException,
        )
    private val byStatus =
        mapOf(
            400 to ::ValidationException,
            401 to ::AuthenticationException,
            402 to ::InsufficientFundsException,
            403 to ::PermissionException,
            404 to ::NotFoundException,
            409 to ::ConflictException,
            429 to ::RateLimitException,
            503 to ::ServiceUnavailableException,
        )

    fun fromResponse(response: ApiResponse): ApiException {
        val envelope = response.jsonObject()?.get("error") as? kotlinx.serialization.json.JsonObject
        var code = "unknown"
        var message = "HTTP ${response.status} from the PaySafe API"
        var requestId = response.requestId
        var param: String? = null
        var details: Map<String, Any?>? = null
        var docUrl: String? = null
        if (envelope != null) {
            envelope.string("code")?.let { code = it }
            envelope.string("message")?.let { message = it }
            envelope.string("request_id")?.let { requestId = it }
            param = envelope.string("param")
            details = (envelope["details"] as? kotlinx.serialization.json.JsonObject)?.let { Json.toPlainMap(it) }
            docUrl = envelope.string("doc_url")
        } else if (response.body.isNotEmpty()) {
            val raw = response.bodyAsString()
            details = mapOf("raw" to raw.take(4096))
        }
        val ctor = byCode[code] ?: byStatus[response.status] ?: if (response.status >= 500) ::InternalException else ::ApiException
        return ctor(response.status, code, message, requestId, param, details, docUrl, response.headers, response.retryAfter, response.rateLimit)
    }

    private fun kotlinx.serialization.json.JsonObject.string(key: String): String? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
}
