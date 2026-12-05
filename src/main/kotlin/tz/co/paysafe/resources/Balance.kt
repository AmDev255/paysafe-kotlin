package tz.co.paysafe.resources

import kotlinx.coroutines.withContext
import tz.co.paysafe.BalanceObject
import tz.co.paysafe.ListParams
import tz.co.paysafe.Page
import tz.co.paysafe.PaySafe
import tz.co.paysafe.RequestOptions
import tz.co.paysafe.Transaction

public class Balance internal constructor(private val client: PaySafe) {
    public fun getBlocking(options: RequestOptions? = null): BalanceObject =
        Resources.decode(client.send("GET", Resources.path("balance"), emptyMap(), null, options), BalanceObject.serializer())

    public suspend fun get(options: RequestOptions? = null): BalanceObject = withContext(client.dispatcher) { getBlocking(options) }

    /** Ledger entries, newest first. */
    public fun transactionsBlocking(
        params: ListParams = ListParams(),
        options: RequestOptions? = null,
    ): Page<Transaction> {
        val response = client.send("GET", Resources.path("transactions"), Resources.query(params.limit, params.cursor), null, options)
        return Page.fromResponse(
            response,
            Transaction.serializer(),
        ) { cursor -> transactionsBlocking(params.copy(cursor = cursor), options) }
    }

    public suspend fun transactions(
        params: ListParams = ListParams(),
        options: RequestOptions? = null,
    ): Page<Transaction> =
        withContext(
            client.dispatcher,
        ) {
            transactionsBlocking(params, options)
        }
}
