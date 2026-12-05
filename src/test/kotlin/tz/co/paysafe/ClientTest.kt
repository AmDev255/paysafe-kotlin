package tz.co.paysafe

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ClientTest {
    private val balance = Support.successOf(Support.fixture("getBalance")).second

    @Test
    fun environmentFromKeyPrefix() {
        val http = OkHttpClient()
        assertEquals(
            Environment.TEST,
            PaySafe.Config().apply {
                apiKey = Support.TEST_KEY
                okHttpClient = http
            }.build().environment,
        )
        assertEquals(
            Environment.LIVE,
            PaySafe.Config().apply {
                apiKey = "paysafe_live_9f2Kx7Qm3Rt8Vw2Yz5Ab1Cd4Ef6Gh9Jk"
                okHttpClient = http
            }.build().environment,
        )
        assertFailsWith<ConfigurationException> { PaySafe.Config().apply { apiKey = "sk_test_abc" }.build() }
    }

    @Test
    fun standardHeaders(): Unit =
        Support.client().use { h ->
            h.enqueueJson(200, balance)
            h.client.balance.getBlocking()
            val req = h.takeRequest()
            assertEquals("Bearer ${Support.TEST_KEY}", req.getHeader("Authorization"))
            assertEquals("application/json", req.getHeader("Accept"))
            assertTrue(req.getHeader("User-Agent")!!.startsWith("paysafe-kotlin/${PaySafe.VERSION}"))
            assertNull(req.getHeader("Content-Type"))
            assertEquals("/v1/balance", req.path)
        }

    @Test
    fun apiVersionHeader(): Unit =
        Support.client { apiVersion = "2026-09-07" }.use { h ->
            h.enqueueJson(200, balance)
            h.client.balance.getBlocking()
            assertEquals("2026-09-07", h.takeRequest().getHeader("PaySafe-Version"))
        }

    @Test
    fun responseMetadataOnModels(): Unit =
        Support.client().use { h ->
            h.enqueueJson(
                200,
                balance,
                mapOf("X-RateLimit-Limit" to "50", "X-RateLimit-Remaining" to "49", "X-RateLimit-Reset" to "1788775205"),
            )
            val b = h.client.balance.getBlocking()
            val r = assertNotNull(b.lastResponse)
            assertEquals(200, r.status)
            assertEquals(Support.REQUEST_ID, r.requestId)
            assertEquals(49L, r.rateLimit?.remaining)
            assertFalse(r.idempotentReplayed)
            assertFalse(Json.json.encodeToString(BalanceObject.serializer(), b).contains("lastResponse"))
        }

    @Test
    fun suspendFunctionsWork(): Unit =
        Support.client().use { h ->
            h.enqueueJson(200, balance)
            val b = runBlocking { h.client.balance.get() }
            assertFalse(b.livemode)
        }

    @Test
    fun lowLevelRequest(): Unit =
        Support.client().use { h ->
            h.enqueueJson(200, balance)
            val r = h.client.request("get", "v1/balance")
            assertEquals(200, r.status)
            assertEquals("/v1/balance", h.takeRequest().path)
        }

    @Test
    fun loggerRecordsWithoutSecrets() {
        val records = mutableListOf<LogRecord>()
        Support.client { logger = { records.add(it) } }.use { h ->
            h.enqueueJson(200, balance)
            h.client.balance.getBlocking()
        }
        assertEquals(1, records.size)
        assertEquals("GET", records[0].method)
        assertEquals("/v1/balance", records[0].path)
        assertEquals(200, records[0].status)
        assertFalse(records.toString().contains(Support.TEST_KEY))
    }
}
