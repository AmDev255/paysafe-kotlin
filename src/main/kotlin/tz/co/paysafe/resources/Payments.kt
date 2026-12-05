package tz.co.paysafe.resources

import kotlinx.coroutines.withContext
import tz.co.paysafe.CreatePaymentParams
import tz.co.paysafe.Json
import tz.co.paysafe.ListPaymentsParams
import tz.co.paysafe.Page
import tz.co.paysafe.PaySafe
import tz.co.paysafe.Payment
import tz.co.paysafe.RequestOptions
import tz.co.paysafe.Validate
import tz.co.paysafe.WaitOptions
import java.time.Duration

public class Payments internal constructor(private val client: PaySafe) {
    public companion object {
        public const val MIN_AMOUNT: Long = 1000
        public const val MAX_AMOUNT: Long = 10_000_000
        public val CHANNELS: List<String> = listOf("mpesa", "tigopesa", "airtel", "halopesa")
        public val STATUSES: List<String> =
            listOf("created", "pending", "processing", "requires_action", "succeeded", "failed", "cancelled", "expired", "partially_refunded", "refunded")
    }

    /**
     * Starts a mobile-money charge (202 Accepted). An Idempotency-Key is generated when [options] has none;
     * read it from `payment.lastResponse?.idempotencyKey` and persist it before retrying yourself.
     */
    public fun createBlocking(
        params: CreatePaymentParams,
        options: RequestOptions? = null,
    ): Payment {
        Validate.amount(params.amount, MIN_AMOUNT, MAX_AMOUNT, "amount")
        Validate.phone(params.customer.phone, "customer.phone")
        Validate.string(params.customer.name, "customer.name", 1, 100)
        Validate.string(params.customer.email, "customer.email", 3, 255)
        Validate.enum(params.currency, "currency", listOf("TZS"))
        Validate.enum(params.channel, "channel", CHANNELS)
        Validate.string(params.reference, "reference", 1, 120)
        Validate.string(params.description, "description", 1, 255)
        params.metadata?.let { Validate.metadata(Json.toPlainMap(it)) }
        params.expiresIn?.let { Validate.amount(it.toLong(), 60, 900, "expires_in") }
        val response =
            client.send(
                "POST",
                Resources.path("payments"),
                emptyMap(),
                Resources.encode(params),
                RequestOptions.withKey(options),
            )
        return Resources.decode(response, Payment.serializer())
    }

    public suspend fun create(
        params: CreatePaymentParams,
        options: RequestOptions? = null,
    ): Payment =
        withContext(client.dispatcher) {
            createBlocking(params, options)
        }

    public fun listBlocking(
        params: ListPaymentsParams = ListPaymentsParams(),
        options: RequestOptions? = null,
    ): Page<Payment> {
        Validate.enum(params.status, "status", STATUSES)
        val q =
            Resources.query(
                params.limit,
                params.cursor,
                "status" to params.status,
                "reference" to params.reference,
                "customer_phone" to params.customerPhone,
                "created_gte" to params.createdGte,
                "created_lte" to params.createdLte,
            )
        val response = client.send("GET", Resources.path("payments"), q, null, options)
        return Page.fromResponse(response, Payment.serializer()) { cursor -> listBlocking(params.copy(cursor = cursor), options) }
    }

    public suspend fun list(
        params: ListPaymentsParams = ListPaymentsParams(),
        options: RequestOptions? = null,
    ): Page<Payment> =
        withContext(
            client.dispatcher,
        ) {
            listBlocking(params, options)
        }

    public fun getBlocking(
        id: String,
        options: RequestOptions? = null,
    ): Payment =
        Resources.decode(client.send("GET", Resources.path("payments", Validate.id(id)), emptyMap(), null, options), Payment.serializer())

    public suspend fun get(
        id: String,
        options: RequestOptions? = null,
    ): Payment =
        withContext(
            client.dispatcher,
        ) { getBlocking(id, options) }

    /** Only payments in created or pending can be cancelled. The API requires an Idempotency-Key here. */
    public fun cancelBlocking(
        id: String,
        reason: String? = null,
        options: RequestOptions? = null,
    ): Payment {
        Validate.string(reason, "reason", 0, 255)
        val body =
            if (reason == null) {
                "{}"
            } else {
                Json.json.encodeToString(
                    kotlinx.serialization.json.JsonObject.serializer(),
                    kotlinx.serialization.json.JsonObject(mapOf("reason" to kotlinx.serialization.json.JsonPrimitive(reason))),
                )
            }
        val response =
            client.send(
                "POST",
                Resources.path("payments", Validate.id(id), "cancel"),
                emptyMap(),
                body.toByteArray(Charsets.UTF_8),
                RequestOptions.withKey(options),
            )
        return Resources.decode(response, Payment.serializer())
    }

    public suspend fun cancel(
        id: String,
        reason: String? = null,
        options: RequestOptions? = null,
    ): Payment =
        withContext(
            client.dispatcher,
        ) {
            cancelBlocking(id, reason, options)
        }

    /** Polls [getBlocking] until the payment is terminal (default every 2 s, up to 2 min). */
    public fun waitForTerminalBlocking(
        id: String,
        options: WaitOptions? = null,
    ): Payment {
        Validate.id(id)
        return Resources.poll(client, {
            getBlocking(id)
        }, { it.status }, { it.isTerminal }, Duration.ofSeconds(2), Duration.ofSeconds(120), options, "payment $id")
    }

    public suspend fun waitForTerminal(
        id: String,
        options: WaitOptions? = null,
    ): Payment =
        withContext(client.dispatcher) {
            waitForTerminalBlocking(id, options)
        }
}
