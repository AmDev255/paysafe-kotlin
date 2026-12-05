package tz.co.paysafe

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TopupsTest {
    private val id = "pay_01KD7Q2M8XN4T6R9V3B5C7E1FH"

    private fun topup(id: String = this.id): JsonObject =
        JsonObject(
            mapOf(
                "id" to JsonPrimitive(id),
                "object" to JsonPrimitive("topup"),
                "status" to JsonPrimitive("created"),
                "amount" to JsonPrimitive(500000),
                "currency" to JsonPrimitive("TZS"),
                "fee" to JsonNull,
                "net" to JsonNull,
                "phone" to JsonPrimitive("+255712345000"),
                "prompt" to JsonPrimitive(false),
                "checkout" to JsonNull,
                "reference" to JsonPrimitive("FLOAT-DEC-03"),
                "description" to JsonPrimitive("Balance top-up"),
                "failure" to JsonNull,
                "livemode" to JsonPrimitive(false),
                "expires_at" to JsonPrimitive("2026-12-03T10:30:00.000Z"),
                "succeeded_at" to JsonNull,
                "created_at" to JsonPrimitive("2026-12-03T10:00:00.000Z"),
                "updated_at" to JsonPrimitive("2026-12-03T10:00:00.000Z"),
            ),
        )

    private fun list(
        items: List<JsonElement>,
        hasMore: Boolean,
        cursor: String?,
    ): JsonObject =
        JsonObject(
            mapOf(
                "object" to JsonPrimitive("list"),
                "data" to JsonArray(items),
                "has_more" to JsonPrimitive(hasMore),
                "next_cursor" to (cursor?.let { JsonPrimitive(it) } ?: JsonNull),
            ),
        )

    @Test
    fun createSendsDocumentedRequest(): Unit =
        Support.client().use { h ->
            h.enqueueJson(202, topup())
            val result =
                h.client.topups.createBlocking(
                    CreateTopupParams(amount = 500000, phone = "+255712345000", prompt = false, reference = "FLOAT-DEC-03"),
                    RequestOptions(idempotencyKey = "topup-1"),
                )
            val req = h.takeRequest()
            assertEquals("POST", req.method)
            assertEquals("/v1/topups", req.path)
            assertEquals("topup-1", req.getHeader("Idempotency-Key"))
            val sent = Json.json.parseToJsonElement(req.body.readUtf8()).jsonObject
            assertEquals(setOf("amount", "phone", "prompt", "reference"), sent.keys)
            assertEquals("500000", sent["amount"]!!.jsonPrimitive.content)
            assertEquals("+255712345000", sent["phone"]!!.jsonPrimitive.content)
            assertFalse(sent["prompt"]!!.jsonPrimitive.boolean)
            assertEquals(id, result.id)
            assertNull(result.checkout)
            assertNull(result.fee)
            assertFalse(result.prompt)
            assertNotNull(result.lastResponse)
        }

    @Test
    fun createGeneratesKeyAndOmitsPrompt(): Unit =
        Support.client().use { h ->
            h.enqueueJson(202, topup())
            h.client.topups.createBlocking(CreateTopupParams(amount = 5000, phone = "+255712345000"))
            val req = h.takeRequest()
            assertNotNull(req.getHeader("Idempotency-Key"))
            assertFalse(Json.json.parseToJsonElement(req.body.readUtf8()).jsonObject.containsKey("prompt"))
        }

    @Test
    fun createValidatesBeforeSending() {
        val ok = CreateTopupParams(amount = 5000, phone = "+255712345000")
        val bad =
            listOf(
                ok.copy(amount = 999),
                ok.copy(amount = 10_000_001),
                ok.copy(phone = "0712345000"),
                ok.copy(currency = "USD"),
                ok.copy(reference = "x".repeat(121)),
                ok.copy(description = "x".repeat(256)),
                ok.copy(expiresIn = 59),
                ok.copy(expiresIn = 86401),
            )
        for (p in bad) {
            Support.client().use { h ->
                assertFailsWith<InvalidRequestException>(p.toString()) { h.client.topups.createBlocking(p) }
                assertEquals(0, h.server.requestCount)
            }
        }
    }

    @Test
    fun getExposesCheckout(): Unit =
        Support.client().use { h ->
            val checkout =
                JsonObject(mapOf("pay_token" to JsonPrimitive("80008000"), "qr" to JsonPrimitive("000201010212"), "url" to JsonNull))
            h.enqueueJson(200, JsonObject(topup() + mapOf("status" to JsonPrimitive("requires_action"), "checkout" to checkout)))
            val result = h.client.topups.getBlocking(id)
            val req = h.takeRequest()
            assertEquals("GET", req.method)
            assertEquals("/v1/topups/$id", req.path)
            assertNull(req.getHeader("Idempotency-Key"))
            assertEquals("80008000", result.checkout?.payToken)
            assertNull(result.checkout?.url)
            assertFalse(result.isTerminal)
        }

    @Test
    fun getRejectsBadId(): Unit =
        Support.client().use { h ->
            assertFailsWith<InvalidRequestException> { h.client.topups.getBlocking("../payments") }
            assertEquals(0, h.server.requestCount)
        }

    @Test
    fun listAutoPagesWithSameLimit(): Unit =
        Support.client().use { h ->
            h.enqueueJson(200, list(listOf(topup("pay_1")), true, "c2"))
            h.enqueueJson(200, list(listOf(topup("pay_2")), false, null))
            val page = h.client.topups.listBlocking(ListParams(limit = 1))
            assertTrue(page.hasMore)
            assertEquals(listOf("pay_1", "pay_2"), page.autoPagingSequence().map { it.id }.toList())
            assertEquals("/v1/topups?limit=1", h.takeRequest().path)
            assertEquals("/v1/topups?limit=1&cursor=c2", h.takeRequest().path)
        }
}
