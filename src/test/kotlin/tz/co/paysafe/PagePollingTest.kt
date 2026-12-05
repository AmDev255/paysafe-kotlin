package tz.co.paysafe

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PagePollingTest {
    private val payment = Support.successOf(Support.fixture("getPayment")).second.jsonObject

    private fun with(
        base: JsonObject,
        field: String,
        value: String,
    ): JsonObject = JsonObject(base + (field to JsonPrimitive(value)))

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
                "next_cursor" to (
                    cursor?.let {
                        JsonPrimitive(it)
                    } ?: JsonNull
                ),
            ),
        )

    @Test
    fun autoPagingKeepsFilters(): Unit =
        Support.client().use { h ->
            h.enqueueJson(200, list(listOf(with(payment, "id", "pay_1"), with(payment, "id", "pay_2")), true, "c2"))
            h.enqueueJson(200, list(listOf(with(payment, "id", "pay_3")), false, null))
            val page = h.client.payments.listBlocking(ListPaymentsParams(status = "succeeded", limit = 2))
            assertEquals(2, page.size)
            assertTrue(page.hasMore)
            assertEquals(listOf("pay_1", "pay_2", "pay_3"), page.autoPagingSequence().map { it.id }.toList())
            assertEquals(2, h.server.requestCount)
            h.takeRequest()
            assertEquals("/v1/payments?limit=2&cursor=c2&status=succeeded", h.takeRequest().path)
        }

    @Test
    fun lastPageHasNoNext(): Unit =
        Support.client().use { h ->
            h.enqueueJson(200, list(emptyList(), false, null))
            val page = h.client.customers.listBlocking()
            assertNull(page.nextPage())
            assertEquals(0, page.size)
        }

    @Test
    fun waitForTerminalReportsUpdates(): Unit =
        Support.client().use { h ->
            for (s in listOf("pending", "processing", "processing", "succeeded")) h.enqueueJson(200, with(payment, "status", s))
            val seen = mutableListOf<String>()
            val p = h.client.payments.waitForTerminalBlocking("pay_01J7A9Q0K3M4N5P6R7S8T9V0W1", WaitOptions(onUpdate = { seen.add(it) }))
            assertEquals("succeeded", p.status)
            assertTrue(p.isSuccessful)
            assertEquals(listOf("pending", "processing", "succeeded"), seen)
            assertEquals(listOf(Duration.ofSeconds(2), Duration.ofSeconds(2), Duration.ofSeconds(2)), h.sleeps.durations)
        }

    @Test
    fun waitTimesOutWithLastObject(): Unit =
        Support.client().use { h ->
            repeat(4) { h.enqueueJson(200, with(payment, "status", "processing")) }
            val e =
                assertFailsWith<PollingTimeoutException> {
                    h.client.payments.waitForTerminalBlocking(
                        "pay_01J7A9Q0K3M4N5P6R7S8T9V0W1",
                        WaitOptions(interval = Duration.ofSeconds(2), timeout = Duration.ofSeconds(6)),
                    )
                }
            assertEquals("processing", (e.lastSeen as Payment).status)
            assertEquals(4, h.server.requestCount)
        }

    @Test
    fun waitCanBeCancelled(): Unit =
        Support.client().use { h ->
            h.enqueueJson(200, with(Support.successOf(Support.fixture("getRefund")).second.jsonObject, "status", "pending"))
            assertFailsWith<PollingTimeoutException> {
                h.client.refunds.waitForTerminalBlocking("rfd_01J7A9Q0K3M4N5P6R7S8T9V0W1", WaitOptions(shouldStop = { true }))
            }
        }

    @Test
    fun waitSlowsDownAfterThirtySeconds(): Unit =
        Support.client().use { h ->
            val transfer = Support.successOf(Support.fixture("getTransfer")).second.jsonObject
            repeat(20) { h.enqueueJson(200, with(transfer, "status", "in_review")) }
            h.enqueueJson(200, with(transfer, "status", "completed"))
            h.client.transfers.waitForTerminalBlocking("trf_01J7A9Q0K3M4N5P6R7S8T9V0W1")
            assertEquals(Duration.ofSeconds(2), h.sleeps.durations.first())
            assertEquals(Duration.ofSeconds(5), h.sleeps.durations.last())
        }
}
