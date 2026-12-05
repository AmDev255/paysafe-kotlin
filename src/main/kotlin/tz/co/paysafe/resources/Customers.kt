package tz.co.paysafe.resources

import kotlinx.coroutines.withContext
import tz.co.paysafe.Customer
import tz.co.paysafe.ListCustomersParams
import tz.co.paysafe.Page
import tz.co.paysafe.PaySafe
import tz.co.paysafe.RequestOptions
import tz.co.paysafe.Validate

public class Customers internal constructor(private val client: PaySafe) {
    public fun listBlocking(
        params: ListCustomersParams = ListCustomersParams(),
        options: RequestOptions? = null,
    ): Page<Customer> {
        Validate.string(params.search, "search", 0, 120)
        val response =
            client.send(
                "GET",
                Resources.path("customers"),
                Resources.query(params.limit, params.cursor, "search" to params.search),
                null,
                options,
            )
        return Page.fromResponse(response, Customer.serializer()) { cursor -> listBlocking(params.copy(cursor = cursor), options) }
    }

    public suspend fun list(
        params: ListCustomersParams = ListCustomersParams(),
        options: RequestOptions? = null,
    ): Page<Customer> =
        withContext(
            client.dispatcher,
        ) {
            listBlocking(params, options)
        }

    public fun getBlocking(
        id: String,
        options: RequestOptions? = null,
    ): Customer =
        Resources.decode(client.send("GET", Resources.path("customers", Validate.id(id)), emptyMap(), null, options), Customer.serializer())

    public suspend fun get(
        id: String,
        options: RequestOptions? = null,
    ): Customer =
        withContext(
            client.dispatcher,
        ) { getBlocking(id, options) }
}
