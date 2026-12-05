package tz.co.paysafe

import kotlinx.serialization.SerializationException
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Webhook signature verification: HMAC-SHA256 over "timestamp.rawBody", constant-time comparison. */
public object Webhooks {
    public const val SIGNATURE_HEADER: String = "PaySafe-Signature"
    public const val DEFAULT_TOLERANCE_SECONDS: Int = 300
    private const val MAX_HEADER_BYTES = 4096
    private const val MAX_PAYLOAD_BYTES = 1024 * 1024

    /** Builds a PaySafe-Signature value. Intended for tests. */
    public fun sign(
        secret: String,
        payload: ByteArray,
        timestamp: Long,
    ): String = "t=$timestamp,v1=${hmacHex(secret, timestamp, payload)}"

    /** True when the raw payload was signed by one of the secrets within the tolerance window. Never throws. */
    public fun verifySignature(
        secret: String,
        payload: ByteArray,
        header: String?,
        tolerance: Int = DEFAULT_TOLERANCE_SECONDS,
        now: Long? = null,
    ): Boolean = verifySignature(listOf(secret), payload, header, tolerance, now)

    public fun verifySignature(
        secrets: List<String>,
        payload: ByteArray,
        header: String?,
        tolerance: Int = DEFAULT_TOLERANCE_SECONDS,
        now: Long? = null,
    ): Boolean = runCatching { check(secrets, payload, header, tolerance, now) }.isSuccess

    /** Verifies the delivery and returns the typed event. Throws [SignatureVerificationException] with a reason. */
    public fun constructEvent(
        secret: String,
        payload: ByteArray,
        header: String?,
        tolerance: Int = DEFAULT_TOLERANCE_SECONDS,
        now: Long? = null,
    ): Event = constructEvent(listOf(secret), payload, header, tolerance, now)

    public fun constructEvent(
        secrets: List<String>,
        payload: ByteArray,
        header: String?,
        tolerance: Int = DEFAULT_TOLERANCE_SECONDS,
        now: Long? = null,
    ): Event {
        check(secrets, payload, header, tolerance, now)
        return try {
            Json.json.decodeFromString(Event.serializer(), payload.toString(Charsets.UTF_8))
        } catch (e: SerializationException) {
            throw SignatureVerificationException(SignatureVerificationException.INVALID_PAYLOAD, "Webhook payload is not an event object")
        } catch (e: IllegalArgumentException) {
            throw SignatureVerificationException(SignatureVerificationException.INVALID_PAYLOAD, "Webhook payload is not an event object")
        }
    }

    private fun check(
        secrets: List<String>,
        payload: ByteArray,
        header: String?,
        tolerance: Int,
        now: Long?,
    ) {
        if (header.isNullOrBlank()) {
            throw SignatureVerificationException(
                SignatureVerificationException.MISSING_HEADER,
                "PaySafe-Signature header is missing",
            )
        }
        if (header.length > MAX_HEADER_BYTES || payload.size > MAX_PAYLOAD_BYTES) {
            throw SignatureVerificationException(SignatureVerificationException.MALFORMED_HEADER, "Webhook header or payload is too large")
        }
        var timestamp: String? = null
        val signatures = mutableListOf<String>()
        for (part in header.split(',')) {
            val eq = part.indexOf('=')
            if (eq < 0) continue
            val key = part.substring(0, eq).trim()
            val value = part.substring(eq + 1).trim()
            when (key) {
                "t" -> timestamp = value
                "v1" -> signatures.add(value.lowercase())
            }
        }
        val t = timestamp?.takeIf { it.all(Char::isDigit) && it.isNotEmpty() }?.toLongOrNull()
        if (t == null || signatures.isEmpty()) {
            throw SignatureVerificationException(
                SignatureVerificationException.MALFORMED_HEADER,
                "PaySafe-Signature header is malformed",
            )
        }
        val current = now ?: (System.currentTimeMillis() / 1000)
        if (kotlin.math.abs(current - t) > tolerance) {
            throw SignatureVerificationException(
                SignatureVerificationException.TIMESTAMP_OUTSIDE_TOLERANCE,
                "Webhook timestamp is outside the tolerance window",
            )
        }
        for (secret in secrets) {
            val expected = hmacHex(secret, t, payload).toByteArray(Charsets.US_ASCII)
            for (signature in signatures) {
                if (MessageDigest.isEqual(expected, signature.toByteArray(Charsets.US_ASCII))) return
            }
        }
        throw SignatureVerificationException(SignatureVerificationException.SIGNATURE_MISMATCH, "Webhook signature does not match")
    }

    private fun hmacHex(
        secret: String,
        timestamp: Long,
        payload: ByteArray,
    ): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        mac.update("$timestamp.".toByteArray(Charsets.UTF_8))
        mac.update(payload)
        return mac.doFinal().joinToString("") { "%02x".format(it) }
    }
}
