package tz.co.paysafe.resources

import kotlinx.coroutines.withContext
import tz.co.paysafe.CreateRefundParams
import tz.co.paysafe.Json
import tz.co.paysafe.ListRefundsParams
import tz.co.paysafe.Page
import tz.co.paysafe.PaySafe
import tz.co.paysafe.Refund
import tz.co.paysafe.RequestOptions
import tz.co.paysafe.Validate
import tz.co.paysafe.WaitOptions
import java.time.Duration

public class Refunds internal constructor(private val client: PaySafe) {
    public companion object {
        public val REASONS: List<String> = listOf("requested_by_customer", "duplicate", "fraudulent", "other")
        public val STATUSES: List<String> = listOf("pending", "processing", "succeeded", "failed", "rejected")
    }

    /** Refunds a succeeded payment (202 Accepted). Omit amount to refund the remaining balance. */
    public fun createBlocking(
        params: CreateRefundParams,
        options: RequestOptions? = null,
    ): Refund {
        Validate.id(params.payment, "payment")
        Validate.optionalAmount(params.amount, 1, Long.MAX_VALUE, "amount")
        Validate.enum(params.reason, "reason", REASONS)
        params.metadata?.let { Validate.metadata(Json.toPlainMap(it)) }
        return Resources.decode(
            client.send("POST", Resources.path("refunds"), emptyMap(), Resources.encode(params), RequestOptions.withKey(options)),
            Refund.serializer(),
        )
    }

    public suspend fun create(
        params: CreateRefundParams,
        options: RequestOptions? = null,
    ): Refund =
        withContext(client.dispatcher) {
            createBlocking(params, options)
        }

    public fun listBlocking(
        params: ListRefundsParams = ListRefundsParams(),
        options: RequestOptions? = null,
    ): Page<Refund> {
        Validate.enum(params.status, "status", STATUSES)
        params.payment?.let { Validate.id(it, "payment") }
        val response =
            client.send(
                "GET",
                Resources.path("refunds"),
                Resources.query(params.limit, params.cursor, "payment" to params.payment, "status" to params.status),
                null,
                options,
            )
        return Page.fromResponse(response, Refund.serializer()) { cursor -> listBlocking(params.copy(cursor = cursor), options) }
    }

    public suspend fun list(
        params: ListRefundsParams = ListRefundsParams(),
        options: RequestOptions? = null,
    ): Page<Refund> =
        withContext(
            client.dispatcher,
        ) {
            listBlocking(params, options)
        }

    public fun getBlocking(
        id: String,
        options: RequestOptions? = null,
    ): Refund =
        Resources.decode(client.send("GET", Resources.path("refunds", Validate.id(id)), emptyMap(), null, options), Refund.serializer())

    public suspend fun get(
        id: String,
        options: RequestOptions? = null,
    ): Refund =
        withContext(
            client.dispatcher,
        ) { getBlocking(id, options) }

    public fun waitForTerminalBlocking(
        id: String,
        options: WaitOptions? = null,
    ): Refund {
        Validate.id(id)
        return Resources.poll(client, {
            getBlocking(id)
        }, { it.status }, { it.isTerminal }, Duration.ofSeconds(1), Duration.ofSeconds(60), options, "refund $id")
    }

    public suspend fun waitForTerminal(
        id: String,
        options: WaitOptions? = null,
    ): Refund =
        withContext(client.dispatcher) {
            waitForTerminalBlocking(id, options)
        }
}
