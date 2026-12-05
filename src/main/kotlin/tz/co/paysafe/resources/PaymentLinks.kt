package tz.co.paysafe.resources

import kotlinx.coroutines.withContext
import tz.co.paysafe.CreatePaymentLinkParams
import tz.co.paysafe.ListPaymentLinksParams
import tz.co.paysafe.Page
import tz.co.paysafe.PaySafe
import tz.co.paysafe.PaymentLink
import tz.co.paysafe.RequestOptions
import tz.co.paysafe.UpdatePaymentLinkParams
import tz.co.paysafe.Validate

public class PaymentLinks internal constructor(private val client: PaySafe) {
    public companion object {
        public val STATUSES: List<String> = listOf("active", "paused", "archived")
    }

    public fun createBlocking(
        params: CreatePaymentLinkParams,
        options: RequestOptions? = null,
    ): PaymentLink {
        Validate.string(params.title, "title", 2, 120)
        Validate.string(params.description, "description", 1, 1000)
        Validate.optionalAmount(params.amount, Payments.MIN_AMOUNT, Payments.MAX_AMOUNT, "amount")
        Validate.optionalAmount(params.minAmount, Payments.MIN_AMOUNT, Payments.MAX_AMOUNT, "min_amount")
        Validate.optionalAmount(params.maxAmount, Payments.MIN_AMOUNT, Payments.MAX_AMOUNT, "max_amount")
        Validate.enum(params.currency, "currency", listOf("TZS"))
        Validate.optionalAmount(params.maxPayments, 1, 1_000_000, "max_payments")
        Validate.dateString(params.expiresAt, "expires_at")
        Validate.string(params.successMessage, "success_message", 1, 255)
        Validate.url(params.redirectUrl, "redirect_url", 500)
        Validate.string(params.logo, "logo", 0, 240)
        Validate.string(params.accentColor, "accent_color", 0, 32)
        return Resources.decode(
            client.send("POST", Resources.path("payment-links"), emptyMap(), Resources.encode(params), options),
            PaymentLink.serializer(),
        )
    }

    public suspend fun create(
        params: CreatePaymentLinkParams,
        options: RequestOptions? = null,
    ): PaymentLink =
        withContext(
            client.dispatcher,
        ) {
            createBlocking(params, options)
        }

    public fun listBlocking(
        params: ListPaymentLinksParams = ListPaymentLinksParams(),
        options: RequestOptions? = null,
    ): Page<PaymentLink> {
        Validate.enum(params.status, "status", STATUSES)
        val response =
            client.send(
                "GET",
                Resources.path("payment-links"),
                Resources.query(params.limit, params.cursor, "status" to params.status),
                null,
                options,
            )
        return Page.fromResponse(response, PaymentLink.serializer()) { cursor -> listBlocking(params.copy(cursor = cursor), options) }
    }

    public suspend fun list(
        params: ListPaymentLinksParams = ListPaymentLinksParams(),
        options: RequestOptions? = null,
    ): Page<PaymentLink> =
        withContext(
            client.dispatcher,
        ) {
            listBlocking(params, options)
        }

    public fun getBlocking(
        id: String,
        options: RequestOptions? = null,
    ): PaymentLink =
        Resources.decode(
            client.send("GET", Resources.path("payment-links", Validate.id(id)), emptyMap(), null, options),
            PaymentLink.serializer(),
        )

    public suspend fun get(
        id: String,
        options: RequestOptions? = null,
    ): PaymentLink =
        withContext(client.dispatcher) {
            getBlocking(id, options)
        }

    /** Pause, resume, archive or edit a link. The amount cannot be changed; archiving is permanent. */
    public fun updateBlocking(
        id: String,
        params: UpdatePaymentLinkParams,
        options: RequestOptions? = null,
    ): PaymentLink {
        Validate.string(params.title, "title", 2, 120)
        Validate.enum(params.status, "status", STATUSES)
        Validate.string(params.description, "description", 1, 1000)
        Validate.optionalAmount(params.maxPayments, 1, 1_000_000, "max_payments")
        Validate.dateString(params.expiresAt, "expires_at")
        Validate.string(params.successMessage, "success_message", 1, 255)
        Validate.url(params.redirectUrl, "redirect_url", 500)
        Validate.string(params.logo, "logo", 0, 240)
        Validate.string(params.accentColor, "accent_color", 0, 32)
        return Resources.decode(
            client.send("PATCH", Resources.path("payment-links", Validate.id(id)), emptyMap(), Resources.encode(params), options),
            PaymentLink.serializer(),
        )
    }

    public suspend fun update(
        id: String,
        params: UpdatePaymentLinkParams,
        options: RequestOptions? = null,
    ): PaymentLink =
        withContext(
            client.dispatcher,
        ) {
            updateBlocking(id, params, options)
        }

    public suspend fun pause(id: String): PaymentLink = update(id, UpdatePaymentLinkParams(status = "paused"))

    public suspend fun resume(id: String): PaymentLink = update(id, UpdatePaymentLinkParams(status = "active"))

    public suspend fun archive(id: String): PaymentLink = update(id, UpdatePaymentLinkParams(status = "archived"))
}
