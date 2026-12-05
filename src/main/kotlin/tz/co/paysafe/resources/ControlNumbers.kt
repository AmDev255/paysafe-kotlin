package tz.co.paysafe.resources

import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import tz.co.paysafe.ControlNumber
import tz.co.paysafe.CreateControlNumberParams
import tz.co.paysafe.InvalidRequestException
import tz.co.paysafe.Json
import tz.co.paysafe.ListControlNumbersParams
import tz.co.paysafe.Page
import tz.co.paysafe.PaySafe
import tz.co.paysafe.RequestOptions
import tz.co.paysafe.Validate

public class ControlNumbers internal constructor(private val client: PaySafe) {
    public companion object {
        public const val MAX_AMOUNT: Long = 1_000_000_000_000L
        public val STATUSES: List<String> = listOf("active", "paid", "expired", "cancelled")
        public val STATES: List<String> = listOf("unpaid", "partial", "paid", "overdue")
        public val MODES: List<String> = listOf("full", "instalment")
    }

    /** Issues a 12-digit pay-by-reference number (201). The number itself is assigned by the server. */
    public fun createBlocking(
        params: CreateControlNumberParams,
        options: RequestOptions? = null,
    ): ControlNumber {
        Validate.required(params.payerName, "payer_name")
        Validate.required(params.title, "title")
        Validate.string(params.payerName, "payer_name", 1, 120)
        Validate.string(params.payerPhone, "payer_phone", 0, 20)
        Validate.string(params.payerEmail, "payer_email", 0, 255)
        Validate.string(params.payerReference, "payer_reference", 0, 120)
        Validate.string(params.title, "title", 1, 150)
        Validate.string(params.description, "description", 0, 500)
        Validate.string(params.reference, "reference", 0, 120)
        Validate.string(params.paymentType, "payment_type", 0, 60)
        Validate.string(params.notes, "notes", 0, 1000)
        Validate.string(params.image, "image", 0, 240)
        Validate.enum(params.mode, "mode", MODES)
        Validate.enum(params.currency, "currency", listOf("TZS"))
        Validate.amount(params.amount, 1, MAX_AMOUNT, "amount")
        params.metadata?.let { Validate.metadata(Json.toPlainMap(it)) }
        Validate.dateString(params.expiresAt, "expires_at")
        params.instalments?.let { list ->
            if (list.isEmpty()) throw InvalidRequestException("instalments must be a non-empty list", "instalments")
            list.forEachIndexed { i, item ->
                Validate.amount(item.amount, 1, MAX_AMOUNT, "instalments[$i].amount")
                Validate.required(item.dueAt, "instalments[$i].due_at")
                Validate.dateString(item.dueAt, "instalments[$i].due_at")
            }
        }
        return Resources.decode(
            client.send("POST", Resources.path("control-numbers"), emptyMap(), Resources.encode(params), options),
            ControlNumber.serializer(),
        )
    }

    public suspend fun create(
        params: CreateControlNumberParams,
        options: RequestOptions? = null,
    ): ControlNumber =
        withContext(
            client.dispatcher,
        ) {
            createBlocking(params, options)
        }

    public fun listBlocking(
        params: ListControlNumbersParams = ListControlNumbersParams(),
        options: RequestOptions? = null,
    ): Page<ControlNumber> {
        Validate.enum(params.status, "status", STATUSES)
        Validate.enum(params.state, "state", STATES)
        Validate.string(params.q, "q", 0, 80)
        val q =
            Resources.query(
                params.limit,
                params.cursor,
                "status" to params.status,
                "state" to params.state,
                "batch" to params.batch,
                "customer" to params.customer,
                "q" to params.q,
            )
        val response = client.send("GET", Resources.path("control-numbers"), q, null, options)
        return Page.fromResponse(response, ControlNumber.serializer()) { cursor -> listBlocking(params.copy(cursor = cursor), options) }
    }

    public suspend fun list(
        params: ListControlNumbersParams = ListControlNumbersParams(),
        options: RequestOptions? = null,
    ): Page<ControlNumber> =
        withContext(
            client.dispatcher,
        ) {
            listBlocking(params, options)
        }

    /** The number with every payment entry recorded against it. */
    public fun getBlocking(
        id: String,
        options: RequestOptions? = null,
    ): ControlNumber =
        Resources.decode(
            client.send("GET", Resources.path("control-numbers", Validate.id(id)), emptyMap(), null, options),
            ControlNumber.serializer(),
        )

    public suspend fun get(
        id: String,
        options: RequestOptions? = null,
    ): ControlNumber =
        withContext(client.dispatcher) {
            getBlocking(id, options)
        }

    /** Only active numbers can be cancelled; the reason (3 to 500 characters) is kept on the number. */
    public fun cancelBlocking(
        id: String,
        reason: String,
        options: RequestOptions? = null,
    ): ControlNumber {
        Validate.string(reason, "reason", 3, 500)
        val body =
            Json.json.encodeToString(
                JsonObject.serializer(),
                JsonObject(mapOf("reason" to JsonPrimitive(reason))),
            ).toByteArray(Charsets.UTF_8)
        return Resources.decode(
            client.send("POST", Resources.path("control-numbers", Validate.id(id), "cancel"), emptyMap(), body, options),
            ControlNumber.serializer(),
        )
    }

    public suspend fun cancel(
        id: String,
        reason: String,
        options: RequestOptions? = null,
    ): ControlNumber =
        withContext(client.dispatcher) {
            cancelBlocking(id, reason, options)
        }
}
