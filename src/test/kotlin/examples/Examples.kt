@file:Suppress("unused")

package examples

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import tz.co.paysafe.ApiException
import tz.co.paysafe.CreateControlNumberParams
import tz.co.paysafe.CreatePaymentLinkParams
import tz.co.paysafe.CreatePaymentParams
import tz.co.paysafe.CreateRefundParams
import tz.co.paysafe.CreateTransferParams
import tz.co.paysafe.CreateWebhookEndpointParams
import tz.co.paysafe.CustomerParams
import tz.co.paysafe.Instalment
import tz.co.paysafe.InsufficientFundsException
import tz.co.paysafe.InvalidStateException
import tz.co.paysafe.Json
import tz.co.paysafe.ListControlNumbersParams
import tz.co.paysafe.ListCustomersParams
import tz.co.paysafe.ListEventsParams
import tz.co.paysafe.ListParams
import tz.co.paysafe.ListPaymentLinksParams
import tz.co.paysafe.ListPaymentsParams
import tz.co.paysafe.NotFoundException
import tz.co.paysafe.PaySafe
import tz.co.paysafe.PollingTimeoutException
import tz.co.paysafe.RequestOptions
import tz.co.paysafe.UpdateWebhookEndpointParams
import tz.co.paysafe.WaitOptions
import tz.co.paysafe.Webhooks
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Runnable examples. Build the test classes, then run one with
 * `java -cp build/classes/kotlin/test:build/classes/kotlin/main:<deps> examples.ExamplesKt <name> [args]`
 * or simply call the functions from a scratch file. Each one reads PAYSAFE_SECRET_KEY.
 */
fun main(args: Array<String>) {
    val name = args.firstOrNull() ?: "auth"
    val rest = args.drop(1)
    when (name) {
        "auth" -> auth()
        "create-payment" -> createPayment(rest.firstOrNull() ?: "+255712340000")
        "get-payment" -> getPayment(rest.first())
        "list-payments" -> listPayments()
        "refund" -> refund(rest.first(), rest.getOrNull(1)?.toLong())
        "payment-link" -> paymentLink()
        "control-number" -> controlNumber()
        "transfer" -> transfer(rest.first())
        "webhook-endpoints" -> webhookEndpoints(rest.first())
        "events" -> events()
        "customers-and-balance" -> customersAndBalance()
        "verify-webhook" -> verifyWebhookSelfTest()
        else -> error("unknown example $name")
    }
}

/** Proves the key works with a read-only call and prints the rate-limit budget. */
fun auth() =
    runBlocking {
        try {
            val client = PaySafe.fromEnvironment()
            val balance = client.balance.get()
            println("Environment : ${client.environment}")
            println("Available   : TZS ${balance.availableAmount()}")
            println("Pending     : TZS ${balance.pendingAmount()}")
            println(
                "Rate limit  : ${balance.lastResponse?.rateLimit?.remaining ?: "?"} remaining of ${balance.lastResponse?.rateLimit?.limit ?: "?"}",
            )
            println("Request id  : ${balance.lastResponse?.requestId}")
        } catch (e: ApiException) {
            System.err.println("API error $e")
        }
    }

/** Creates a TZS 10,000 payment with a persisted idempotency key, then polls until it is terminal. */
fun createPayment(phone: String) =
    runBlocking {
        val orderId = "order-" + UUID.randomUUID().toString().take(8)
        // Store the key with the order before sending, so a crash and restart reuses it instead of charging twice.
        val keyFile = File(System.getProperty("java.io.tmpdir"), "paysafe-$orderId.key")
        val key = if (keyFile.exists()) keyFile.readText() else "$orderId-attempt-1"
        keyFile.writeText(key)
        val client = PaySafe.fromEnvironment()
        try {
            val payment =
                client.payments.create(
                    CreatePaymentParams(
                        amount = 10000,
                        currency = "TZS",
                        customer = CustomerParams(phone, name = "Amina Juma"),
                        reference = orderId,
                        description = "Order $orderId",
                        metadata = JsonObject(mapOf("order_id" to JsonPrimitive(orderId))),
                    ),
                    RequestOptions.idempotencyKey(key),
                )
            val replayed = if (payment.lastResponse?.idempotentReplayed == true) ", replayed" else ""
            println("Created ${payment.id} status=${payment.status} (HTTP ${payment.lastResponse?.status}$replayed)")
            val done = client.payments.waitForTerminal(payment.id, WaitOptions(onUpdate = { println("  $it") }))
            if (done.isSuccessful) {
                println(
                    "Paid: amount ${done.amount} fee ${done.fee} net ${done.net}",
                )
            } else {
                println("Not paid: ${done.status} ${done.failure?.code ?: ""}")
            }
        } catch (e: PollingTimeoutException) {
            println("Still pending after the timeout; rely on the webhook")
        } catch (e: ApiException) {
            System.err.println("API error $e")
        } finally {
            keyFile.delete()
        }
    }

/** Retrieves a payment by id and waits for a terminal state. */
fun getPayment(id: String) =
    runBlocking {
        val client = PaySafe.fromEnvironment()
        try {
            var payment = client.payments.get(id)
            println("${payment.id} ${payment.status} TZS ${payment.amount} for ${payment.customer?.phone}")
            if (!payment.isTerminal) {
                payment = client.payments.waitForTerminal(payment.id)
                println("Final status: ${payment.status}")
            }
        } catch (e: NotFoundException) {
            System.err.println("No such payment in this project and environment")
        }
    }

/** Lists succeeded payments from the last 7 days, walking every page. */
fun listPayments() =
    runBlocking {
        val client = PaySafe.fromEnvironment()
        val page =
            client.payments.list(
                ListPaymentsParams(status = "succeeded", createdGte = Instant.now().minus(7, ChronoUnit.DAYS).toString(), limit = 50),
            )
        var total = 0L
        for (p in page.autoPagingSequence()) {
            println("${p.createdAt} ${p.id} TZS ${p.amount} ${p.reference ?: ""}")
            total += p.amount
        }
        println("Total: TZS $total")
    }

/** Refunds part of a succeeded payment and waits for the result. */
fun refund(
    paymentId: String,
    amount: Long?,
) = runBlocking {
    val client = PaySafe.fromEnvironment()
    try {
        val refund =
            client.refunds.create(
                CreateRefundParams(paymentId, amount = amount, reason = "requested_by_customer"),
                RequestOptions.idempotencyKey("refund-$paymentId-1"),
            )
        println("Refund ${refund.id} ${refund.status}")
        val done = client.refunds.waitForTerminal(refund.id)
        println("Final: ${done.status} ${done.failureReason ?: ""}")
    } catch (e: InsufficientFundsException) {
        println("Not enough available balance: have ${e.available}, need ${e.requested}")
    } catch (e: InvalidStateException) {
        println("Cannot refund: ${e.message}")
    }
}

/** Creates a hosted payment link, lists links, then pauses and archives the new one. */
fun paymentLink() =
    runBlocking {
        val client = PaySafe.fromEnvironment()
        val link =
            client.paymentLinks.create(
                CreatePaymentLinkParams(
                    title = "Workshop ticket",
                    description = "One seat, Saturday session",
                    amount = 25000,
                    collectName = true,
                    collectEmail = true,
                    maxPayments = 50,
                    expiresAt = Instant.now().plus(14, ChronoUnit.DAYS).toString(),
                ),
            )
        println("Share this: ${link.url} (${link.id})")
        for (item in client.paymentLinks.list(
            ListPaymentLinksParams(status = "active", limit = 10),
        )) println("${item.id} ${item.title} paid ${item.paidCount}/${item.maxPayments ?: "∞"}")
        val paused = client.paymentLinks.pause(link.id)
        println("Paused: ${paused.status} state=${paused.state}")
        println("Archived: ${client.paymentLinks.archive(link.id).status}")
    }

/** Issues a control number for an invoice, reads it back with its payment entries, then cancels it. */
fun controlNumber() =
    runBlocking {
        val client = PaySafe.fromEnvironment()
        val number =
            client.controlNumbers.create(
                CreateControlNumberParams(
                    payerName = "Amina Juma", payerPhone = "+255712340000", payerReference = "STU-2024-0091", title = "Term 2 school fees", reference = "INV-2026-0042",
                    paymentType = "fees", mode = "instalment", amount = 450000, expiresAt = "2026-12-31",
                    instalments = listOf(Instalment(225000, "2026-11-30T00:00:00Z"), Instalment(225000, "2026-12-31T00:00:00Z")),
                ),
            )
        println("Control number ${number.formatted} (${number.id}) pay at ${number.payUrl}")
        val detail = client.controlNumbers.get(number.id)
        println("Balance TZS ${detail.balance}, ${detail.entries.size} entries, ${detail.paymentStatus}")
        for (e in detail.entries) println("  ${e.paidAt} ${e.status} ${e.amount} via ${e.method}")
        for (item in client.controlNumbers.list(
            ListControlNumbersParams(state = "unpaid", limit = 5),
        )) println("${item.formatted} ${item.payer.name} owes ${item.balance}")
        println("Cancelled: ${client.controlNumbers.cancel(number.id, "Issued in error during SDK example").status}")
    }

/** Sends TZS 5,000 to another PaySafe project by handle and lists recent transfers. */
fun transfer(to: String) =
    runBlocking {
        val client = PaySafe.fromEnvironment()
        try {
            var t =
                client.transfers.create(
                    CreateTransferParams(to, 5000, note = "Shared delivery cost"),
                    RequestOptions.idempotencyKey("transfer-$to-${LocalDate.now()}"),
                )
            println("Transfer ${t.id} ${t.status} to ${t.to.name} (${t.to.organization})")
            if (!t.isTerminal) {
                t = client.transfers.waitForTerminal(t.id)
                println("Review finished: ${t.status}")
            }
        } catch (e: InsufficientFundsException) {
            println("Not enough available balance (have ${e.available})")
        }
        for (item in client.transfers.list(
            ListParams(limit = 5),
        )) println("${item.createdAt} ${item.direction} ${item.amount} ${item.status}")
    }

/** Registers a webhook endpoint, stores its secret, disables it and deletes it again. */
fun webhookEndpoints(url: String) =
    runBlocking {
        val client = PaySafe.fromEnvironment()
        val endpoint =
            client.webhookEndpoints.create(
                CreateWebhookEndpointParams(
                    url,
                    description = "Order fulfilment",
                    events = listOf("payment.succeeded", "payment.failed", "refund.succeeded"),
                ),
            )
        // The secret is returned once. Put it in your secret store as PAYSAFE_WEBHOOK_SECRET.
        println("Endpoint ${endpoint.id} created; secret starts with ${endpoint.secret?.take(20)}…")
        for (item in client.webhookEndpoints.list()) println("${item.id} ${item.status} ${item.url} streak=${item.failureStreak}")
        println("Now ${client.webhookEndpoints.update(endpoint.id, UpdateWebhookEndpointParams(status = "DISABLED")).status}")
        client.webhookEndpoints.delete(endpoint.id)
        println("Deleted")
    }

/** Lists recent payment events and shows the delivery attempts for the newest one. */
fun events() =
    runBlocking {
        val client = PaySafe.fromEnvironment()
        val events =
            client.events.list(
                ListEventsParams(type = "payment.succeeded", from = Instant.now().minus(1, ChronoUnit.DAYS).toString(), limit = 10),
            )
        for (e in events) println("${e.createdAt} ${e.id} ${e.payment()?.id ?: ""}")
        events.data.firstOrNull()?.let { first ->
            val detail = client.events.get(first.id)
            for (d in detail.deliveries) println(
                "  attempt ${d.attempt} ${d.status} HTTP ${d.responseStatus ?: "-"} ${d.latencyMs ?: "-"}ms",
            )
        }
    }

/** Reads the balance, the latest ledger entries and recent customers. */
fun customersAndBalance() =
    runBlocking {
        val client = PaySafe.fromEnvironment()
        val balance = client.balance.get()
        println("Available TZS ${balance.availableAmount()}, pending TZS ${balance.pendingAmount()}")
        for (tx in client.balance.transactions(
            ListParams(limit = 5),
        )) println("${tx.createdAt} ${tx.direction} ${tx.bucket} ${tx.amount} → ${tx.balanceAfter}")
        for (c in client.customers.list(
            ListCustomersParams(limit = 5),
        )) println("${c.id} ${c.phone} paid ${c.paymentCount ?: 0} times, TZS ${c.totalPaid ?: 0}")
    }

/** Verifies the shared webhook test vector; see examples/webhooks/KtorWebhook.kt for a server. */
fun verifyWebhookSelfTest() {
    val v = Json.json.parseToJsonElement(File("tests/fixtures/webhook-vector.json").readText()).jsonObject
    val event =
        Webhooks.constructEvent(
            v["secret"]!!.jsonPrimitive.content,
            v["body"]!!.jsonPrimitive.content.toByteArray(),
            v["header"]!!.jsonPrimitive.content,
            now = v["nowValid"]!!.jsonPrimitive.content.toLong(),
        )
    println("Self-test ok: ${event.type} ${event.payment()?.id}")
}
