package tz.co.paysafe

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import tz.co.paysafe.Support.arr
import tz.co.paysafe.Support.bool
import tz.co.paysafe.Support.int
import tz.co.paysafe.Support.obj
import tz.co.paysafe.Support.str
import java.time.Duration
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RetryTest {
    private val errors: Map<String, KClass<out PaySafeException>> =
        mapOf(
            "ApiError" to ApiException::class,
            "ApiConnectionError" to ApiConnectionException::class,
            "IdempotencyConflictError" to IdempotencyConflictException::class,
            "ValidationError" to ValidationException::class,
            "InternalError" to InternalException::class,
            "ProviderError" to ProviderException::class,
        )

    private inline fun <reified T> minimal(f: JsonObject): T =
        Json.json.decodeFromJsonElement(
            kotlinx.serialization.serializer<T>(),
            f["minimalBody"]!!,
        )

    private fun call(
        c: PaySafe,
        op: String,
        f: JsonObject,
    ): Any? =
        when (op) {
            "getBalance" -> c.balance.getBlocking()
            "getPayment" -> c.payments.getBlocking("pay_01J7A9Q0K3M4N5P6R7S8T9V0W1")
            "listPayments" -> c.payments.listBlocking()
            "createPayment" -> c.payments.createBlocking(minimal(f))
            "createRefund" -> c.refunds.createBlocking(minimal(f))
            "createWebhookEndpoint" -> c.webhookEndpoints.createBlocking(minimal(f))
            else -> error("unsupported operation $op")
        }

    @Test
    fun scenarios() {
        for (sc in Support.fixture("retry-scenarios").arr("scenarios")!!.map { it.jsonObject }) {
            val name = sc.str("name")!!
            val f = Support.fixture(sc.str("request")!!)
            val (code, body, headers) = Support.successOf(f)
            val hasTimeout = sc.arr("sequence")!!.any { it.jsonObject.bool("timeout") == true }
            Support.client(timeout = if (hasTimeout) Duration.ofMillis(300) else Duration.ofSeconds(30)).use { h ->
                for (step in sc.arr("sequence")!!.map { it.jsonObject }) {
                    when {
                        step.bool("networkError") == true -> h.enqueueDisconnect()
                        step.bool("timeout") == true -> h.enqueueHang()
                        step.containsKey(
                            "rawBody",
                        ) -> h.enqueueRaw(step.int("status")!!, step.str("rawBody")!!, mapOf("Content-Type" to "text/html"))
                        step.int("status")!! < 300 -> h.enqueueJson(code, body, headers + Support.headerMap(step["headers"]))
                        else -> {
                            val ec = step.str("code") ?: "internal_error"
                            h.enqueueJson(
                                step.int("status")!!,
                                """{"error":{"code":"$ec","message":"$ec","request_id":"req_x"}}""",
                                Support.headerMap(step["headers"]),
                            )
                        }
                    }
                }
                val expect = sc.obj("expect")!!
                var result: Any? = null
                var raised: PaySafeException? = null
                try {
                    result = call(h.client, sc.str("request")!!, f)
                } catch (e: PaySafeException) {
                    raised = e
                }
                val expectedError = expect.str("error")
                if (expectedError != null) {
                    val r = assertNotNull(raised, "$name: expected $expectedError")
                    assertTrue(errors[expectedError]!!.isInstance(r), "$name: got $r")
                    expect.str("code")?.let { assertEquals(it, (r as ApiException).code, name) }
                } else {
                    assertNull(raised, "$name: $raised")
                }
                assertEquals(expect.int("attempts"), h.server.requestCount, "$name attempt count")
                if (expect.bool("sameIdempotencyKey") == true) {
                    val keys = (1..h.server.requestCount).mapNotNull { h.takeRequest().getHeader("Idempotency-Key") }.toSet()
                    assertEquals(1, keys.size, name)
                    assertTrue(keys.first().isNotEmpty(), name)
                }
                expect.int("sleptAtLeastMs")?.let { assertTrue(h.sleeps.total().toMillis() >= it, name) }
                expect.bool("idempotentReplayed")?.let { assertEquals(it, (result as Payment).lastResponse!!.idempotentReplayed, name) }
            }
        }
    }

    @Test
    fun timeoutIsDistinguished(): Unit =
        Support.client(maxRetries = 0, timeout = Duration.ofMillis(300)).use { h ->
            h.enqueueHang()
            assertFailsWith<ApiTimeoutException> { h.client.balance.getBlocking() }
        }

    @Test
    fun perRequestMaxRetriesAndGeneratedKeyReuse(): Unit =
        Support.client().use { h ->
            h.enqueueJson(503, """{"error":{"code":"service_unavailable","message":"x","request_id":"r"}}""")
            assertFailsWith<ApiException> {
                h.client.payments.createBlocking(
                    CreatePaymentParams(10000, CustomerParams("+255712340000")),
                    RequestOptions(idempotencyKey = "k-1", maxRetries = 0),
                )
            }
            assertEquals(1, h.server.requestCount)
            h.takeRequest()
            val (code, body, headers) = Support.successOf(Support.fixture("createPayment"))
            h.enqueueJson(500, """{"error":{"code":"internal_error","message":"x","request_id":"r"}}""")
            h.enqueueJson(code, body, headers)
            val p = h.client.payments.createBlocking(CreatePaymentParams(10000, CustomerParams("+255712340000")))
            val key = p.lastResponse!!.idempotencyKey!!
            assertEquals(36, key.length)
            assertEquals(key, h.takeRequest().getHeader("Idempotency-Key"))
            assertEquals(key, h.takeRequest().getHeader("Idempotency-Key"))
        }
}
