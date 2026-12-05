package tz.co.paysafe

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ErrorsTest {
    private val cases =
        listOf(
            Triple(400, "validation_error", ValidationException::class) to false,
            Triple(401, "authentication_error", AuthenticationException::class) to false,
            Triple(403, "permission_error", PermissionException::class) to false,
            Triple(403, "feature_disabled", FeatureDisabledException::class) to false,
            Triple(404, "not_found", NotFoundException::class) to false,
            Triple(402, "insufficient_funds", InsufficientFundsException::class) to false,
            Triple(409, "conflict", ConflictException::class) to false,
            Triple(409, "idempotency_conflict", IdempotencyConflictException::class) to false,
            Triple(409, "idempotency_in_progress", IdempotencyInProgressException::class) to true,
            Triple(409, "invalid_state", InvalidStateException::class) to false,
            Triple(429, "rate_limited", RateLimitException::class) to true,
            Triple(502, "provider_error", ProviderException::class) to false,
            Triple(503, "provider_unavailable", ProviderUnavailableException::class) to true,
            Triple(503, "service_unavailable", ServiceUnavailableException::class) to true,
            Triple(500, "internal_error", InternalException::class) to true,
        )

    @Test
    fun everyDocumentedCodeMapsToItsClass() {
        for ((spec, retryable) in cases) {
            val (status, code, cls) = spec
            Support.client(maxRetries = 0).use { h ->
                h.enqueueJson(
                    status,
                    """{"error":{"code":"$code","message":"m","request_id":"req_1","param":"amount","details":{"scope":"api:key"},"doc_url":"https://paysafe.co.tz/docs/errors#$code"}}""",
                    mapOf("Retry-After" to "3"),
                )
                val e = assertFailsWith<ApiException>(code) { h.client.balance.getBlocking() }
                assertEquals(cls, e::class, code)
                assertEquals(status, e.status)
                assertEquals(code, e.code)
                assertEquals("req_1", e.requestId)
                assertEquals("amount", e.param)
                assertEquals("api:key", e.details?.get("scope"))
                assertEquals(3, e.retryAfter)
                assertEquals(retryable, e.isRetryable, code)
                assertTrue(e.toString().contains(code))
            }
        }
    }

    @Test
    fun unknownCodeFallsBackToStatus(): Unit =
        Support.client(maxRetries = 0).use { h ->
            h.enqueueJson(404, """{"error":{"code":"brand_new","message":"x","request_id":"r"}}""")
            val a = assertFailsWith<ApiException> { h.client.balance.getBlocking() }
            assertIs<NotFoundException>(a)
            assertEquals("brand_new", a.code)
            h.enqueueJson(418, """{"error":{"code":"teapot","message":"x","request_id":"r"}}""")
            val b = assertFailsWith<ApiException> { h.client.balance.getBlocking() }
            assertEquals(ApiException::class, b::class)
            h.enqueueRaw(500, "oops", mapOf("X-Request-ID" to "req_h"))
            val c = assertFailsWith<ApiException> { h.client.balance.getBlocking() }
            assertIs<InternalException>(c)
            assertEquals("req_h", c.requestId)
            assertEquals("unknown", c.code)
        }

    @Test
    fun helpersOnSpecificErrors(): Unit =
        Support.client(maxRetries = 0).use { h ->
            h.enqueueJson(
                403,
                """{"error":{"code":"permission_error","message":"x","request_id":"r","details":{"code":"ip_not_allowed","ip":"2a02::1"}}}""",
            )
            val p = assertFailsWith<PermissionException> { h.client.balance.getBlocking() }
            assertTrue(p.isIpNotAllowed)
            assertEquals("2a02::1", p.observedIp)
            h.enqueueJson(
                402,
                """{"error":{"code":"insufficient_funds","message":"x","request_id":"r","details":{"available":10,"requested":20}}}""",
            )
            val f = assertFailsWith<InsufficientFundsException> { h.client.balance.getBlocking() }
            assertEquals(10L, f.available)
            assertEquals(20L, f.requested)
        }
}
