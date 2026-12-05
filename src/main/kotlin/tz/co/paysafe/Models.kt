package tz.co.paysafe

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonObject

/** Every API object carries the response it came from. */
public abstract class Model {
    @Transient
    public var lastResponse: ApiResponse? = null
}

@Serializable
public data class PaymentCustomer(val phone: String, val name: String? = null, val email: String? = null)

@Serializable
public data class PaymentFailure(val code: String? = null, val message: String? = null)

@Serializable
public data class Payment(
    val id: String,
    val `object`: String = "payment",
    val status: String,
    val amount: Long,
    val currency: String = "TZS",
    val amountRefunded: Long = 0,
    val fee: Long = 0,
    val net: Long = 0,
    val customer: PaymentCustomer? = null,
    val channel: String? = null,
    val reference: String? = null,
    val description: String? = null,
    val paymentLink: String? = null,
    val metadata: JsonObject? = null,
    val failure: PaymentFailure? = null,
    val livemode: Boolean = false,
    val expiresAt: String? = null,
    val succeededAt: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
) : Model() {
    public val isTerminal: Boolean get() = status in TERMINAL_STATUSES
    public val isSuccessful: Boolean get() = status in SUCCESSFUL_STATUSES

    public companion object {
        public val TERMINAL_STATUSES: Set<String> = setOf("succeeded", "failed", "cancelled", "expired", "partially_refunded", "refunded")
        public val SUCCESSFUL_STATUSES: Set<String> = setOf("succeeded", "partially_refunded", "refunded")
    }
}

@Serializable
public data class PaymentLink(
    val id: String,
    val `object`: String = "payment_link",
    val url: String,
    val title: String,
    val description: String? = null,
    val amountType: String = "fixed",
    val amount: Long? = null,
    val minAmount: Long? = null,
    val maxAmount: Long? = null,
    val currency: String = "TZS",
    val collectName: Boolean = false,
    val collectEmail: Boolean = false,
    val maxPayments: Long? = null,
    val paidCount: Long = 0,
    val paidAmount: Long = 0,
    val expiresAt: String? = null,
    val status: String,
    val state: String = "",
    val successMessage: String? = null,
    val redirectUrl: String? = null,
    val logo: String? = null,
    val logoUrl: String? = null,
    val accentColor: String? = null,
    val livemode: Boolean = false,
    val createdAt: String = "",
    val updatedAt: String = "",
) : Model()

@Serializable
public data class ControlNumberPayer(
    val name: String = "",
    val phone: String? = null,
    val email: String? = null,
    val reference: String? = null,
)

@Serializable
public data class ControlNumberEntry(
    val id: String,
    val `object`: String = "control_number_entry",
    val controlNumber: String = "",
    val source: String = "",
    val payment: String? = null,
    val amount: Long = 0,
    val currency: String = "TZS",
    val method: String = "",
    val providerReference: String? = null,
    val paidAt: String = "",
    val status: String = "",
    val receiptNumber: String? = null,
    val recordedBy: String? = null,
    val verifiedBy: String? = null,
    val verifiedAt: String? = null,
    val rejectedAt: String? = null,
    val rejectReason: String? = null,
    val reversedAt: String? = null,
    val reverseReason: String? = null,
    val note: String? = null,
    val createdAt: String = "",
)

/** A control number; [entries] is only populated by `controlNumbers.get`. */
@Serializable
public data class ControlNumber(
    val id: String,
    val `object`: String = "control_number",
    val number: String = "",
    val formatted: String = "",
    val batch: String? = null,
    val customer: String? = null,
    val payer: ControlNumberPayer = ControlNumberPayer(),
    val title: String = "",
    val description: String? = null,
    val reference: String? = null,
    val paymentType: String? = null,
    val mode: String = "full",
    val amount: Long = 0,
    val paidAmount: Long = 0,
    val balance: Long = 0,
    val progressPercent: Long = 0,
    val currency: String = "TZS",
    val paymentCount: Long = 0,
    val status: String,
    val paymentStatus: String = "",
    val notes: String? = null,
    val metadata: JsonObject? = null,
    val issuedAt: String = "",
    val expiresAt: String? = null,
    val paidAt: String? = null,
    val lastPaidAt: String? = null,
    val cancelledAt: String? = null,
    val cancelReason: String? = null,
    val payUrl: String = "",
    val livemode: Boolean = false,
    val image: String? = null,
    val imageUrl: String? = null,
    val createdAt: String = "",
    val entries: List<ControlNumberEntry> = emptyList(),
) : Model() {
    public val isTerminal: Boolean get() = status in setOf("paid", "expired", "cancelled")
}

@Serializable
public data class TransferParty(
    val handle: String? = null,
    val name: String = "",
    val organization: String = "",
    val verified: Boolean = false,
)

@Serializable
public data class Transfer(
    val id: String,
    val `object`: String = "transfer",
    val direction: String = "",
    val amount: Long,
    val currency: String = "TZS",
    val note: String? = null,
    val status: String,
    val from: TransferParty = TransferParty(),
    val to: TransferParty = TransferParty(),
    val livemode: Boolean = false,
    val createdAt: String = "",
    val completedAt: String? = null,
) : Model() {
    public val isTerminal: Boolean get() = status in setOf("completed", "rejected", "reversed")
}

@Serializable
public data class Refund(
    val id: String,
    val `object`: String = "refund",
    val payment: String,
    val amount: Long,
    val currency: String = "TZS",
    val status: String,
    val reason: String? = null,
    val failureReason: String? = null,
    val metadata: JsonObject? = null,
    val createdAt: String = "",
    val completedAt: String? = null,
) : Model() {
    public val isTerminal: Boolean get() = status in setOf("succeeded", "failed", "rejected")
    public val isSuccessful: Boolean get() = status == "succeeded"
}

@Serializable
public data class TopupCheckout(val payToken: String? = null, val qr: String? = null, val url: String? = null)

/** A payment into your own project balance. Its id is the id of the underlying payment (`pay_...`). */
@Serializable
public data class Topup(
    val id: String,
    val `object`: String = "topup",
    val status: String,
    val amount: Long,
    val currency: String = "TZS",
    val fee: Long? = null,
    val net: Long? = null,
    val phone: String? = null,
    val prompt: Boolean = true,
    val checkout: TopupCheckout? = null,
    val reference: String? = null,
    val description: String? = null,
    val failure: PaymentFailure? = null,
    val livemode: Boolean = false,
    val expiresAt: String? = null,
    val succeededAt: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
) : Model() {
    public val isTerminal: Boolean get() = status in Payment.TERMINAL_STATUSES
    public val isSuccessful: Boolean get() = status in Payment.SUCCESSFUL_STATUSES
}

@Serializable
public data class Money(val amount: Long, val currency: String = "TZS")

@Serializable
public data class BalanceObject(
    val `object`: String = "balance",
    val livemode: Boolean = false,
    val available: List<Money> = emptyList(),
    val pending: List<Money> = emptyList(),
) : Model() {
    public fun availableAmount(currency: String = "TZS"): Long = available.firstOrNull { it.currency == currency }?.amount ?: 0

    public fun pendingAmount(currency: String = "TZS"): Long = pending.firstOrNull { it.currency == currency }?.amount ?: 0
}

@Serializable
public data class Transaction(
    val id: String,
    val `object`: String = "transaction",
    val type: String = "",
    val direction: String = "",
    val bucket: String = "",
    val amount: Long = 0,
    val balanceAfter: Long = 0,
    val currency: String = "TZS",
    val source: JsonObject? = null,
    val description: String? = null,
    val createdAt: String = "",
) : Model()

@Serializable
public data class Customer(
    val id: String,
    val `object`: String = "customer",
    val phone: String = "",
    val name: String? = null,
    val email: String? = null,
    val totalPaid: Long? = null,
    val paymentCount: Long? = null,
    val firstSeenAt: String? = null,
    val lastSeenAt: String? = null,
) : Model()

/** A webhook endpoint; [secret] is only present on the create response. */
@Serializable
public data class WebhookEndpoint(
    val id: String,
    val `object`: String = "webhook_endpoint",
    val livemode: Boolean = false,
    val url: String = "",
    val description: String? = null,
    val events: List<String> = emptyList(),
    val status: String = "",
    val failureStreak: Long = 0,
    val disabledReason: String? = null,
    val disabledAt: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
    val secret: String? = null,
) : Model() {
    public val isEnabled: Boolean get() = status == "ENABLED"
}

@Serializable
public data class WebhookDelivery(
    val id: String,
    val `object`: String = "webhook_delivery",
    val endpointId: String = "",
    val eventId: String = "",
    val attempt: Long = 0,
    val status: String = "",
    val isReplay: Boolean = false,
    val responseStatus: Int? = null,
    val responseBody: String? = null,
    val latencyMs: Long? = null,
    val error: String? = null,
    val scheduledAt: String = "",
    val deliveredAt: String? = null,
    val nextRetryAt: String? = null,
)

@Serializable
public data class EventData(val `object`: JsonObject)

/** A webhook event; [deliveries] is populated by `events.get`. */
@Serializable
public data class Event(
    val id: String,
    val `object`: String = "event",
    val type: String,
    val apiVersion: String = "",
    val livemode: Boolean = false,
    val created: Long = 0,
    val createdAt: String = "",
    val data: EventData,
    val deliveries: List<WebhookDelivery> = emptyList(),
) : Model() {
    public val dataObject: JsonObject get() = data.`object`

    private inline fun <reified T> decodeIf(prefix: String): T? =
        if (type.startsWith(prefix)) {
            runCatching {
                Json.json.decodeFromJsonElement<T>(kotlinx.serialization.serializer(), dataObject)
            }.getOrNull()
        } else {
            null
        }

    public fun payment(): Payment? = decodeIf("payment.")

    public fun refund(): Refund? = decodeIf("refund.")

    public fun transfer(): Transfer? = decodeIf("transfer.")

    public fun controlNumber(): ControlNumber? = decodeIf("control_number.")

    public companion object {
        public val TYPES: List<String> =
            listOf(
                "payment.pending", "payment.processing", "payment.requires_action", "payment.succeeded", "payment.failed", "payment.expired", "payment.cancelled",
                "refund.pending", "refund.succeeded", "refund.failed",
                "payout.processing", "payout.paid", "payout.failed",
                "transfer.sent", "transfer.received", "transfer.in_review", "transfer.rejected", "transfer.reversed",
                "control_number.partially_paid", "control_number.paid", "control_number.expired", "control_number.cancelled",
            )
    }
}

// Request parameters. Null fields are omitted from the JSON.

@Serializable
public data class CustomerParams(val phone: String, val name: String? = null, val email: String? = null)

@Serializable
public data class CreatePaymentParams(
    val amount: Long,
    val customer: CustomerParams,
    val currency: String? = null,
    val reference: String? = null,
    val description: String? = null,
    val metadata: JsonObject? = null,
    val expiresIn: Int? = null,
    /** mpesa, tigopesa, airtel or halopesa; inferred from the phone prefix when omitted. */
    val channel: String? = null,
)

public data class ListPaymentsParams(
    val limit: Int? = null,
    val cursor: String? = null,
    val status: String? = null,
    val reference: String? = null,
    val customerPhone: String? = null,
    val createdGte: String? = null,
    val createdLte: String? = null,
)

@Serializable
public data class CreatePaymentLinkParams(
    val title: String,
    val description: String? = null,
    val amount: Long? = null,
    val minAmount: Long? = null,
    val maxAmount: Long? = null,
    val currency: String? = null,
    val collectName: Boolean? = null,
    val collectEmail: Boolean? = null,
    val maxPayments: Long? = null,
    /** RFC 3339 timestamp. */
    val expiresAt: String? = null,
    val successMessage: String? = null,
    val redirectUrl: String? = null,
    val logo: String? = null,
    val accentColor: String? = null,
)

@Serializable
public data class UpdatePaymentLinkParams(
    val title: String? = null,
    val description: String? = null,
    val maxPayments: Long? = null,
    val expiresAt: String? = null,
    /** active, paused or archived. */
    val status: String? = null,
    val successMessage: String? = null,
    val redirectUrl: String? = null,
    val collectName: Boolean? = null,
    val collectEmail: Boolean? = null,
    val logo: String? = null,
    val accentColor: String? = null,
)

public data class ListPaymentLinksParams(val limit: Int? = null, val cursor: String? = null, val status: String? = null)

@Serializable
public data class Instalment(val amount: Long, val dueAt: String)

@Serializable
public data class CreateControlNumberParams(
    val payerName: String,
    val title: String,
    val amount: Long,
    val payerPhone: String? = null,
    val payerEmail: String? = null,
    val payerReference: String? = null,
    val description: String? = null,
    val reference: String? = null,
    val paymentType: String? = null,
    /** full or instalment. */
    val mode: String? = null,
    val currency: String? = null,
    /** RFC 3339 instant or YYYY-MM-DD. */
    val expiresAt: String? = null,
    val notes: String? = null,
    val instalments: List<Instalment>? = null,
    val metadata: JsonObject? = null,
    val image: String? = null,
)

public data class ListControlNumbersParams(
    val limit: Int? = null,
    val cursor: String? = null,
    val status: String? = null,
    val state: String? = null,
    val batch: String? = null,
    val customer: String? = null,
    val q: String? = null,
)

@Serializable
public data class CreateRefundParams(
    val payment: String,
    /** Omit to refund the remaining balance. */
    val amount: Long? = null,
    /** requested_by_customer, duplicate, fraudulent or other. */
    val reason: String? = null,
    val metadata: JsonObject? = null,
)

public data class ListRefundsParams(val limit: Int? = null, val cursor: String? = null, val payment: String? = null, val status: String? = null)

@Serializable
public data class CreateTopupParams(
    val amount: Long,
    /** The payer's mobile number. */
    val phone: String,
    /** Push a mobile-money prompt to [phone] (API default true); false opens the order only. */
    val prompt: Boolean? = null,
    val currency: String? = null,
    val reference: String? = null,
    val description: String? = null,
    /** Seconds until an unpaid top-up expires, 60 to 86400 (API default 1800). */
    val expiresIn: Int? = null,
)

public data class ListParams(val limit: Int? = null, val cursor: String? = null)

public data class ListCustomersParams(val limit: Int? = null, val cursor: String? = null, val search: String? = null)

@Serializable
public data class CreateTransferParams(val to: String, val amount: Long, val currency: String? = null, val note: String? = null)

@Serializable
public data class CreateWebhookEndpointParams(val url: String, val description: String? = null, val events: List<String>? = null)

@Serializable
public data class UpdateWebhookEndpointParams(
    val url: String? = null,
    val description: String? = null,
    val events: List<String>? = null,
    /** ENABLED or DISABLED. */
    val status: String? = null,
)

public data class ListEventsParams(
    val limit: Int? = null,
    val cursor: String? = null,
    val type: String? = null,
    val from: String? = null,
    val to: String? = null,
    val resourceId: String? = null,
)
