package tz.co.paysafe.resources

import kotlinx.coroutines.withContext
import tz.co.paysafe.CreateTransferParams
import tz.co.paysafe.ListParams
import tz.co.paysafe.Page
import tz.co.paysafe.PaySafe
import tz.co.paysafe.RequestOptions
import tz.co.paysafe.Transfer
import tz.co.paysafe.Validate
import tz.co.paysafe.WaitOptions
import java.time.Duration

public class Transfers internal constructor(private val client: PaySafe) {
    /** Moves money from this project's available balance to another PaySafe project (201). */
    public fun createBlocking(
        params: CreateTransferParams,
        options: RequestOptions? = null,
    ): Transfer {
        Validate.required(params.to, "to")
        Validate.string(params.to, "to", 3, 31)
        Validate.amount(params.amount, 1, Long.MAX_VALUE, "amount")
        Validate.enum(params.currency, "currency", listOf("TZS"))
        Validate.string(params.note, "note", 0, 140)
        return Resources.decode(
            client.send("POST", Resources.path("transfers"), emptyMap(), Resources.encode(params), RequestOptions.withKey(options)),
            Transfer.serializer(),
        )
    }

    public suspend fun create(
        params: CreateTransferParams,
        options: RequestOptions? = null,
    ): Transfer =
        withContext(client.dispatcher) {
            createBlocking(params, options)
        }

    public fun listBlocking(
        params: ListParams = ListParams(),
        options: RequestOptions? = null,
    ): Page<Transfer> {
        val response = client.send("GET", Resources.path("transfers"), Resources.query(params.limit, params.cursor), null, options)
        return Page.fromResponse(response, Transfer.serializer()) { cursor -> listBlocking(params.copy(cursor = cursor), options) }
    }

    public suspend fun list(
        params: ListParams = ListParams(),
        options: RequestOptions? = null,
    ): Page<Transfer> =
        withContext(
            client.dispatcher,
        ) {
            listBlocking(params, options)
        }

    public fun getBlocking(
        id: String,
        options: RequestOptions? = null,
    ): Transfer =
        Resources.decode(client.send("GET", Resources.path("transfers", Validate.id(id)), emptyMap(), null, options), Transfer.serializer())

    public suspend fun get(
        id: String,
        options: RequestOptions? = null,
    ): Transfer =
        withContext(
            client.dispatcher,
        ) { getBlocking(id, options) }

    public fun waitForTerminalBlocking(
        id: String,
        options: WaitOptions? = null,
    ): Transfer {
        Validate.id(id)
        return Resources.poll(client, {
            getBlocking(id)
        }, { it.status }, { it.isTerminal }, Duration.ofSeconds(2), Duration.ofSeconds(120), options, "transfer $id")
    }

    public suspend fun waitForTerminal(
        id: String,
        options: WaitOptions? = null,
    ): Transfer =
        withContext(client.dispatcher) {
            waitForTerminalBlocking(id, options)
        }
}
