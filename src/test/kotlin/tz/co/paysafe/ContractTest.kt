package tz.co.paysafe

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import tz.co.paysafe.Support.arr
import tz.co.paysafe.Support.int
import tz.co.paysafe.Support.obj
import tz.co.paysafe.Support.str
import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ContractTest {
    private val id = "pay_01J7A9Q0K3M4N5P6R7S8T9V0W1"
    private val key = "order-8812-attempt-1"
    private val keyed = RequestOptions(idempotencyKey = key)

    private inline fun <reified T> body(f: JsonObject): T =
        Json.json.decodeFromJsonElement(
            kotlinx.serialization.serializer<T>(),
            f["body"]!!,
        )

    private fun q(f: JsonObject): JsonObject = f["query"]!!.jsonObject

    private val calls: Map<String, (PaySafe, JsonObject) -> Any?> =
        mapOf(
            "createPayment" to { c, f -> c.payments.createBlocking(body(f), keyed) },
            "listPayments" to {
                    c,
                    f,
                ->
                q(f).let {
                    c.payments.listBlocking(ListPaymentsParams(it.int("limit"), it.str("cursor"), it.str("status"), it.str("reference"), it.str("customer_phone"), it.str("created_gte"), it.str("created_lte")))
                }
            },
            "getPayment" to { c, _ -> c.payments.getBlocking(id) },
            "cancelPayment" to { c, f -> c.payments.cancelBlocking(id, f.obj("body")?.str("reason"), keyed) },
            "createPaymentLink" to { c, f -> c.paymentLinks.createBlocking(body(f)) },
            "listPaymentLinks" to {
                    c,
                    f,
                ->
                q(f).let { c.paymentLinks.listBlocking(ListPaymentLinksParams(it.int("limit"), it.str("cursor"), it.str("status"))) }
            },
            "getPaymentLink" to { c, _ -> c.paymentLinks.getBlocking(id) },
            "updatePaymentLink" to { c, f -> c.paymentLinks.updateBlocking(id, body(f)) },
            "createControlNumber" to { c, f -> c.controlNumbers.createBlocking(body(f)) },
            "listControlNumbers" to {
                    c,
                    f,
                ->
                q(f).let {
                    c.controlNumbers.listBlocking(ListControlNumbersParams(it.int("limit"), it.str("cursor"), it.str("status"), it.str("state"), it.str("batch"), it.str("customer"), it.str("q")))
                }
            },
            "getControlNumber" to { c, _ -> c.controlNumbers.getBlocking(id) },
            "cancelControlNumber" to { c, f -> c.controlNumbers.cancelBlocking(id, f.obj("body")!!.str("reason")!!) },
            "createRefund" to { c, f -> c.refunds.createBlocking(body(f), keyed) },
            "listRefunds" to {
                    c,
                    f,
                ->
                q(f).let { c.refunds.listBlocking(ListRefundsParams(it.int("limit"), it.str("cursor"), it.str("payment"), it.str("status"))) }
            },
            "getRefund" to { c, _ -> c.refunds.getBlocking(id) },
            "getBalance" to { c, _ -> c.balance.getBlocking() },
            "listTransactions" to { c, f -> q(f).let { c.balance.transactionsBlocking(ListParams(it.int("limit"), it.str("cursor"))) } },
            "listCustomers" to {
                    c,
                    f,
                ->
                q(f).let { c.customers.listBlocking(ListCustomersParams(it.int("limit"), it.str("cursor"), it.str("search"))) }
            },
            "getCustomer" to { c, _ -> c.customers.getBlocking(id) },
            "createTransfer" to { c, f -> c.transfers.createBlocking(body(f), keyed) },
            "listTransfers" to { c, f -> q(f).let { c.transfers.listBlocking(ListParams(it.int("limit"), it.str("cursor"))) } },
            "getTransfer" to { c, _ -> c.transfers.getBlocking(id) },
            "listWebhookEndpoints" to { c, _ -> c.webhookEndpoints.listBlocking() },
            "createWebhookEndpoint" to { c, f -> c.webhookEndpoints.createBlocking(body(f)) },
            "getWebhookEndpoint" to { c, _ -> c.webhookEndpoints.getBlocking(id) },
            "updateWebhookEndpoint" to { c, f -> c.webhookEndpoints.updateBlocking(id, body(f)) },
            "deleteWebhookEndpoint" to { c, _ -> c.webhookEndpoints.deleteBlocking(id) },
            "listEvents" to {
                    c,
                    f,
                ->
                q(f).let {
                    c.events.listBlocking(ListEventsParams(it.int("limit"), it.str("cursor"), it.str("type"), it.str("from"), it.str("to"), it.str("resourceId")))
                }
            },
            "getEvent" to { c, _ -> c.events.getBlocking(id) },
        )

    private val operations: List<String> = Support.fixture("index").arr("operations")!!.map { it.jsonObject.str("operationId")!! }

    @Test
    fun everyOperationHasACall() = assertEquals(operations.sorted(), calls.keys.sorted())

    private fun parseQuery(path: String): Map<String, String> {
        val raw = path.substringAfter('?', "")
        if (raw.isEmpty()) return emptyMap()
        return raw.split('&').associate {
                pair ->
            pair.substringBefore('=').let { URLDecoder.decode(it, "UTF-8") } to URLDecoder.decode(pair.substringAfter('='), "UTF-8")
        }
    }

    @Test
    fun requestMatchesFixtureAndSuccessParses() {
        for (op in operations) {
            val f = Support.fixture(op)
            val (code, body, headers) = Support.successOf(f)
            Support.client().use { h ->
                h.enqueueJson(code, body, headers)
                val result = calls[op]!!(h.client, f)
                val req = h.takeRequest()
                assertEquals(f.str("method"), req.method, op)
                assertEquals(f.str("resolvedPath"), req.path!!.substringBefore('?'), op)
                val want = q(f).filterValues { it !is JsonNull }.mapValues { it.value.jsonPrimitive.content }
                assertEquals(want, parseQuery(req.path!!), op)
                assertEquals("Bearer ${Support.TEST_KEY}", req.getHeader("Authorization"))
                if (f.obj(
                        "headers",
                    )!!.containsKey(
                        "Idempotency-Key",
                    )
                ) {
                    assertEquals(key, req.getHeader("Idempotency-Key"), op)
                } else {
                    assertNull(req.getHeader("Idempotency-Key"), op)
                }
                val fixtureBody = f["body"]
                if (fixtureBody != null && fixtureBody !is JsonNull) {
                    assertEquals("application/json", req.getHeader("Content-Type")?.substringBefore(';'), op)
                    assertEquals(fixtureBody, Json.json.parseToJsonElement(req.body.readUtf8()), "$op body")
                } else {
                    assertEquals(0, req.bodySize, op)
                }
                if (body is JsonNull) {
                    assertNull(result as? Model, op)
                } else {
                    val obj = body.jsonObject
                    when {
                        obj.str("object") == "list" && op != "listWebhookEndpoints" -> {
                            val page = result as Page<*>
                            assertEquals(obj.arr("data")!!.size, page.size, op)
                            assertEquals((obj["has_more"] as JsonPrimitive).content.toBoolean(), page.hasMore, op)
                        }
                        op == "listWebhookEndpoints" -> assertEquals(obj.arr("data")!!.size, (result as List<*>).size, op)
                        else -> {
                            val model = assertNotNull(result as? Model, op)
                            assertEquals(Support.REQUEST_ID, model.lastResponse?.requestId, op)
                            val back = Json.json.parseToJsonElement(encode(model)).jsonObject
                            for ((k, v) in obj) {
                                if (k in setOf("entries", "deliveries")) continue
                                val got = back[k]
                                if (v is JsonNull && got == null) continue
                                assertEquals(v, got, "$op field $k")
                            }
                        }
                    }
                }
            }
        }
    }

    private val full = kotlinx.serialization.json.Json(Json.json) { encodeDefaults = true }

    private fun encode(model: Model): String =
        when (model) {
            is Payment -> full.encodeToString(Payment.serializer(), model)
            is PaymentLink -> full.encodeToString(PaymentLink.serializer(), model)
            is ControlNumber -> full.encodeToString(ControlNumber.serializer(), model)
            is Refund -> full.encodeToString(Refund.serializer(), model)
            is BalanceObject -> full.encodeToString(BalanceObject.serializer(), model)
            is Customer -> full.encodeToString(Customer.serializer(), model)
            is Transfer -> full.encodeToString(Transfer.serializer(), model)
            is WebhookEndpoint -> full.encodeToString(WebhookEndpoint.serializer(), model)
            is Event -> full.encodeToString(Event.serializer(), model)
            else -> error("unknown model ${model::class}")
        }

    @Test
    fun everyDocumentedErrorRaisesTheMappedException() {
        for (op in operations) {
            val f = Support.fixture(op)
            for ((code, r) in f.obj("responses")!!) {
                if (code.startsWith("2")) continue
                val status = code.substringBefore('_').toInt()
                val response = r.jsonObject
                Support.client(maxRetries = 0).use { h ->
                    h.enqueueJson(status, response["body"], Support.headerMap(response["headers"]))
                    val e = assertFailsWith<ApiException>("$op $code") { calls[op]!!(h.client, f) }
                    assertEquals(status, e.status, "$op $code")
                    assertEquals(response.str("code"), e.code, "$op $code")
                    assertEquals(response.obj("body")!!.obj("error")!!.str("request_id"), e.requestId)
                    response.obj("headers")?.str("Retry-After")?.let { assertEquals(it.toInt(), e.retryAfter) }
                    assertTrue(e.headers.isNotEmpty())
                }
            }
        }
    }
}
