package tz.co.paysafe

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SecurityTest {
    @Test
    fun idsThatCouldChangeThePathAreRejected() {
        for (id in listOf("../balance", "pay_1/cancel", "pay_1?limit=1", "pay_1#x", "pay%2F1", "pay 1", "pay_1\n", "", "a".repeat(65))) {
            Support.client().use { h ->
                assertFailsWith<InvalidRequestException>(id) { h.client.payments.getBlocking(id) }
                assertEquals(0, h.server.requestCount)
            }
        }
    }

    @Test
    fun idsAndQueryValuesAreEncoded(): Unit =
        Support.client().use { h ->
            h.enqueueJson(200, Support.successOf(Support.fixture("getPayment")).second)
            h.client.payments.getBlocking("pay_01J7A9Q0K3M4N5P6R7S8T9V0W1")
            assertEquals("/v1/payments/pay_01J7A9Q0K3M4N5P6R7S8T9V0W1", h.takeRequest().path)
            h.enqueueJson(200, Support.successOf(Support.fixture("listPayments")).second)
            h.client.payments.listBlocking(ListPaymentsParams(reference = "order&x=1 #2", limit = 5))
            assertEquals("/v1/payments?limit=5&reference=order%26x%3D1%20%232", h.takeRequest().path)
        }

    @Test
    fun headerInjectionAndProtectedHeadersAreRejected() {
        for (value in listOf("abc\r\nX-Injected: 1", "abc\nX", "abc\u0000")) {
            assertFailsWith<InvalidRequestException> { RequestOptions(headers = mapOf("X-Custom" to value)) }
        }
        assertFailsWith<InvalidRequestException> { RequestOptions(idempotencyKey = "key\r\nX: 1") }
        assertFailsWith<InvalidRequestException> { RequestOptions(requestId = "bad id") }
        assertFailsWith<InvalidRequestException> { RequestOptions(headers = mapOf("authorization" to "Bearer other")) }
    }

    @Test
    fun unsafeBaseUrlsAreRejected() {
        for (url in listOf(
            "http://api.paysafe.co.tz",
            "https://user:pass@api.paysafe.co.tz",
            "https://api.paysafe.co.tz/?x=1",
            "https://api.paysafe.co.tz/#x",
            "api.paysafe.co.tz",
            "https://api.paysafe.co.tz\n",
            "ftp://api.paysafe.co.tz",
        )) {
            assertFailsWith<ConfigurationException>(url) {
                PaySafe.Config().apply {
                    apiKey = Support.TEST_KEY
                    baseUrl = url
                    okHttpClient = OkHttpClient()
                }.build()
            }
        }
        PaySafe.Config().apply {
            apiKey = Support.TEST_KEY
            baseUrl = "http://localhost:8088"
            okHttpClient = OkHttpClient()
        }.build()
        PaySafe.Config().apply {
            apiKey = Support.TEST_KEY
            baseUrl = "http://api.internal"
            allowInsecureHttp = true
            okHttpClient = OkHttpClient()
        }.build()
        assertFailsWith<ConfigurationException> { PaySafe.Config().apply { apiKey = Support.TEST_KEY + "\n" }.build() }
    }

    @Test
    fun redirectsAreNeverFollowed(): Unit =
        Support.client().use { h ->
            h.enqueueRaw(302, "", mapOf("Location" to "https://evil.invalid/steal"))
            val e = assertFailsWith<ApiException> { h.client.balance.getBlocking() }
            assertEquals("unexpected_redirect", e.code)
            assertEquals(1, h.server.requestCount)
        }

    @Test
    fun oversizedBodiesAndMetadataAreRejectedBeforeSending(): Unit =
        Support.client().use { h ->
            val base = CreatePaymentParams(10000, CustomerParams("+255712340000"))
            assertFailsWith<InvalidRequestException> {
                h.client.payments.createBlocking(base.copy(metadata = JsonObject(mapOf("big" to JsonPrimitive("b".repeat(70000))))))
            }
            assertFailsWith<InvalidRequestException> {
                h.client.payments.createBlocking(base.copy(metadata = JsonObject(mapOf("x" to JsonPrimitive("y".repeat(9000))))))
            }
            assertEquals(0, h.server.requestCount)
        }

    @Test
    fun amountsPhonesAndEnumsAreValidated(): Unit =
        Support.client().use { h ->
            for (amount in listOf(0L, 999L, 10_000_001L, -5L)) {
                val e =
                    assertFailsWith<InvalidRequestException> {
                        h.client.payments.createBlocking(
                            CreatePaymentParams(amount, CustomerParams("+255712340000")),
                        )
                    }
                assertEquals("amount", e.param)
            }
            for (phone in listOf("0712340000", "+25571234000", "+255 712 340 000", "+1255712340000", "+255712340000\n")) {
                val e =
                    assertFailsWith<InvalidRequestException> {
                        h.client.payments.createBlocking(
                            CreatePaymentParams(10000, CustomerParams(phone)),
                        )
                    }
                assertEquals("customer.phone", e.param)
            }
            assertFailsWith<InvalidRequestException> {
                h.client.payments.createBlocking(CreatePaymentParams(10000, CustomerParams("+255712340000"), channel = "paypal"))
            }
            assertFailsWith<InvalidRequestException> {
                h.client.webhookEndpoints.createBlocking(CreateWebhookEndpointParams("http://merchant.example/hook"))
            }
            assertFailsWith<InvalidRequestException> { h.client.payments.listBlocking(ListPaymentsParams(cursor = "c".repeat(201))) }
        }

    @Test
    fun oversizedResponsesAreRefusedWithoutRetry(): Unit =
        Support.client().use { h ->
            h.server.enqueue(
                okhttp3.mockwebserver.MockResponse().setResponseCode(
                    200,
                ).setBody(
                    "x",
                ).setHeader("Content-Length", "16777217").setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AT_END),
            )
            assertFailsWith<ApiConnectionException> { h.client.balance.getBlocking() }
            assertEquals(1, h.server.requestCount)
        }

    @Test
    fun nonJsonErrorBodiesAreTruncatedAndKeyNeverLeaks(): Unit =
        Support.client(maxRetries = 0).use { h ->
            h.enqueueRaw(400, "<b>".repeat(5000), mapOf("Content-Type" to "text/html"))
            val e = assertFailsWith<ApiException> { h.client.balance.getBlocking() }
            assertEquals("unknown", e.code)
            assertTrue((e.details?.get("raw") as String).length <= 4096)
            assertFalse(e.toString().contains(Support.TEST_KEY))
            assertFalse(e.headers.toString().contains(Support.TEST_KEY))
        }

    @Test
    fun webhookInputSizesAreBounded() {
        val v = Support.fixture("webhook-vector")
        val secret = (v["secret"] as JsonPrimitive).content
        val now = (v["nowValid"] as JsonPrimitive).content.toLong()
        assertFalse(Webhooks.verifySignature(secret, "x".repeat(1048577).toByteArray(), (v["header"] as JsonPrimitive).content, now = now))
        assertFalse(Webhooks.verifySignature(secret, (v["body"] as JsonPrimitive).content.toByteArray(), "t".repeat(5000), now = now))
    }
}
