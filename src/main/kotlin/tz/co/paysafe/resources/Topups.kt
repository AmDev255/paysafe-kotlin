package tz.co.paysafe.resources

import kotlinx.coroutines.withContext
import tz.co.paysafe.CreateTopupParams
import tz.co.paysafe.ListParams
import tz.co.paysafe.Page
import tz.co.paysafe.PaySafe
import tz.co.paysafe.RequestOptions
import tz.co.paysafe.Topup
import tz.co.paysafe.Validate

public class Topups internal constructor(private val client: PaySafe) {
    public companion object {
        public const val MIN_AMOUNT: Long = 1000
        public const val MAX_AMOUNT: Long = 10_000_000
    }

    /**
     * Opens a top-up into your own balance (202 Accepted). An Idempotency-Key is generated when [options] has none.
     * `checkout` is null in the first response; call [get] a moment later to read it.
     */
    public fun createBlocking(
        params: CreateTopupParams,
        options: RequestOptions? = null,
    ): Topup {
        Validate.amount(params.amount, MIN_AMOUNT, MAX_AMOUNT, "amount")
        Validate.phone(params.phone, "phone")
        Validate.enum(params.currency, "currency", listOf("TZS"))
        Validate.string(params.reference, "reference", 1, 120)
        Validate.string(params.description, "description", 1, 255)
        params.expiresIn?.let { Validate.amount(it.toLong(), 60, 86400, "expires_in") }
        return Resources.decode(
            client.send("POST", Resources.path("topups"), emptyMap(), Resources.encode(params), RequestOptions.withKey(options)),
            Topup.serializer(),
        )
    }

    public suspend fun create(
        params: CreateTopupParams,
        options: RequestOptions? = null,
    ): Topup =
        withContext(client.dispatcher) {
            createBlocking(params, options)
        }

    public fun listBlocking(
        params: ListParams = ListParams(),
        options: RequestOptions? = null,
    ): Page<Topup> {
        val response = client.send("GET", Resources.path("topups"), Resources.query(params.limit, params.cursor), null, options)
        return Page.fromResponse(response, Topup.serializer()) { cursor -> listBlocking(params.copy(cursor = cursor), options) }
    }

    public suspend fun list(
        params: ListParams = ListParams(),
        options: RequestOptions? = null,
    ): Page<Topup> =
        withContext(
            client.dispatcher,
        ) {
            listBlocking(params, options)
        }

    /** The id is the id of the underlying payment (`pay_...`). */
    public fun getBlocking(
        id: String,
        options: RequestOptions? = null,
    ): Topup = Resources.decode(client.send("GET", Resources.path("topups", Validate.id(id)), emptyMap(), null, options), Topup.serializer())

    public suspend fun get(
        id: String,
        options: RequestOptions? = null,
    ): Topup =
        withContext(
            client.dispatcher,
        ) { getBlocking(id, options) }
}
