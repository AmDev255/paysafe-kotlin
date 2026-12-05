# PaySafe Kotlin SDK

Official Kotlin library for the [PaySafe](https://paysafe.co.tz) payments API. Accept mobile-money payments in Tanzania, issue refunds, control numbers and payment links, move money between projects, and receive signed webhooks.

Part of the [PaySafe SDK directory](https://github.com/AmDev255/paysafe-sdks). API reference: https://paysafe.co.tz/docs.

## Features

- Every served PaySafe API operation (29 operations, 10 resources) with typed request and response models
- Sandbox and production selected automatically from the key prefix
- Safe retries that honour `Retry-After`, idempotency keys that survive retries, cursor pagination helpers
- Polling helpers that wait for a payment, refund or transfer to reach a terminal state
- Webhook signature verification with secret rotation support and constant-time comparison
- One structured exception per documented error code, every error carries the request id
- Configurable timeouts, base URL, logger and HTTP client

## Installation

```kotlin
dependencies {
    implementation("tz.co.paysafe:paysafe-kotlin:0.1.0")
}
```

## Requirements

Kotlin 1.9 or newer on JDK 17 or newer. Uses OkHttp 4 and kotlinx.serialization; suspend functions need kotlinx-coroutines.

## Authentication

Create a secret key in the dashboard under API keys. Test keys start with `paysafe_test_`, live keys with `paysafe_live_`. Keep keys on the server; never ship them in browsers or mobile apps. The SDK reads `PAYSAFE_SECRET_KEY` when no key is passed.

## Sandbox setup

Use a `paysafe_test_` key. The sandbox is the same API with a simulated provider; the last four digits of the customer phone choose the outcome (`0000` succeeds, `1111` is declined, `4444` expires, see the [Sandbox guide](https://paysafe.co.tz/docs/sandbox)).

## Production setup

Switch to a `paysafe_live_` key once your organisation is verified. Register a live webhook endpoint and add your server's address to the project's IP allowlist. Nothing else changes.

## Quickstart

```kotlin
import tz.co.paysafe.*

val client = PaySafe.Config().apply { apiKey = System.getenv("PAYSAFE_SECRET_KEY") }.build() // paysafe_test_… selects the sandbox

suspend fun charge() {
    val payment = client.payments.create(
        CreatePaymentParams(
            amount = 10000, // TZS, integer
            customer = CustomerParams(phone = "+255712340000", name = "Amina Juma"),
            reference = "order-8812",
        ),
        RequestOptions.idempotencyKey("order-8812-attempt-1"), // persist the key before calling
    )
    println("${payment.id} ${payment.status}") // 202 Accepted: still pending

    val done = client.payments.waitForTerminal(payment.id) // or wait for the webhook
    if (done.isSuccessful) println("Paid, net TZS ${done.net}")
}
```

## Supported API resources

| Resource | Operations |
|---|---|
| Payments | create, list, get, cancel, waitForTerminal |
| Payment links | create, list, get, update |
| Control numbers | create, list, get, cancel |
| Refunds | create, list, get, waitForTerminal |
| Top-ups | create, list, get |
| Balance | get, transactions |
| Customers | list, get |
| Transfers | create, list, get, waitForTerminal |
| Webhook endpoints | list, create, get, update, delete |
| Events | list, get |
| Webhooks | verifySignature, constructEvent |

Planned by PaySafe and not yet served (not included): `ping`, payouts (`createPayout`, `getPayout`), `rotateWebhookEndpointSecret`.

## Usage examples

Runnable programs live in `src/test/kotlin/examples/Examples.kt` (see [`examples/README.md`](examples/README.md)): authentication, creating and polling a payment, listing with pagination, refunds, payment links, control numbers, transfers, webhook endpoints, events, customers and balance, and a webhook self-test, plus a Ktor server under `examples/webhooks/`.

Every resource exposes suspend functions (`create`, `list`, `get`, …) that run on the configured dispatcher, plus `*Blocking` twins for non-coroutine code. Lists return a `Page<T>` with `data`, `hasMore`, `nextCursor`, `nextPage()` and `autoPagingSequence()`.

```kotlin
// Pagination
client.payments.list(ListPaymentsParams(status = "succeeded", limit = 100)).autoPagingSequence().forEach { }

// Top-ups: add money to your own balance (prompt = false opens the order for token, QR or hosted-page payment)
val topup = client.topups.create(CreateTopupParams(amount = 500000, phone = "+255712345000", prompt = false, reference = "FLOAT-DEC-03"))
val latest = client.topups.get(topup.id) // latest.checkout holds payToken, qr and url once the order is open

// Refunds
val refund = client.refunds.create(CreateRefundParams(payment = payment.id, amount = 5000, reason = "requested_by_customer"))

// Payment links and control numbers
val link = client.paymentLinks.create(CreatePaymentLinkParams(title = "Workshop ticket", amount = 25000))
val number = client.controlNumbers.create(CreateControlNumberParams(payerName = "Amina Juma", title = "Term 2 fees", amount = 450000))

// Transfers, balance, customers, events
val transfer = client.transfers.create(CreateTransferParams(to = "merchant_shop", amount = 5000))
val balance = client.balance.get()
val customer = client.customers.get("cus_…")
val event = client.events.get("evt_…")

// Webhook endpoints (the secret is returned once)
val endpoint = client.webhookEndpoints.create(CreateWebhookEndpointParams(url = "https://example.com/paysafe", events = listOf("payment.succeeded")))
```

Models are `@Serializable` data classes mirroring the API JSON (snake_case mapped to camelCase); nullable fields are null. Every returned object carries `lastResponse` with `status`, `requestId`, `rateLimit`, `idempotentReplayed` and the `idempotencyKey` that was sent. `RequestOptions` sets `idempotencyKey`, `requestId`, `timeout`, `maxRetries` and extra headers. The client is thread-safe and uses OkHttp; pass your own `OkHttpClient` through `Config.okHttpClient` (redirects are disabled on a copy).

Retries: 429 and 503 wait for `Retry-After`; `idempotency_in_progress` waits one second; 5xx and network errors are retried only when the request is idempotent (GET, PATCH, DELETE, or a POST with an idempotency key). The SDK generates a UUID key for `payments.create`, `refunds.create`, `transfers.create` and `payments.cancel` when you do not pass one; pass your own key derived from the order to survive process restarts.

Security: ids, filters, headers and amounts are validated before any request; path and query values are percent-encoded; the base URL must be https (plain http only for localhost or `allowInsecureHttp`); redirects are never followed; response bodies are capped at 16 MB; the key never appears in exceptions or logs.

## Error handling

Every non-2xx response throws a subclass of `ApiException` chosen by the error code, with `status`, `code`, `message`, `requestId`, `param`, `details`, `docUrl`, `retryAfter` and `rateLimit`:

```kotlin
try {
    client.payments.cancel(id)
} catch (e: ValidationException) {        // 400: fix the request (e.param names the field)
} catch (e: InvalidStateException) {      // 409: read the object and decide again
} catch (e: RateLimitException) {         // 429 after retries: back off e.retryAfter seconds
} catch (e: ApiException) {               // anything else from the API; e.toString() is "code (status) message [request_id]"
} catch (e: ApiConnectionException) {     // no response at all (DNS, TLS, timeout: ApiTimeoutException)
} catch (e: InvalidRequestException) {    // rejected locally before any request was sent
}
```

Classes: ValidationException, AuthenticationException, PermissionException (`isIpNotAllowed`, `observedIp`), FeatureDisabledException, NotFoundException, InsufficientFundsException (`available`, `requested`), ConflictException, IdempotencyConflictException, IdempotencyInProgressException, InvalidStateException, RateLimitException (`scope`), ProviderException, ProviderUnavailableException, ServiceUnavailableException, InternalException, ApiConnectionException, ApiTimeoutException, ResponseTooLargeException, SignatureVerificationException, PollingTimeoutException, ConfigurationException, InvalidRequestException. Unknown codes map by HTTP status.

## Webhook integration

Verify the raw body before parsing it. `Webhooks.constructEvent` checks the `PaySafe-Signature` header (HMAC-SHA256 over `t.body`, 300 s tolerance, constant-time comparison, several `v1=` values during rotation) and returns a typed `Event`:

```kotlin
val rawBody: ByteArray = call.receive() // exact bytes, never re-serialised JSON
try {
    val event = Webhooks.constructEvent(System.getenv("PAYSAFE_WEBHOOK_SECRET"), rawBody, call.request.header("PaySafe-Signature"))
    if (event.type == "payment.succeeded") event.payment()?.let { markPaid(it.reference) } // deduplicate on event.id first
} catch (e: SignatureVerificationException) {
    call.respond(HttpStatusCode.BadRequest)
}
```

`Webhooks.verifySignature` returns a Boolean instead of throwing; the `List<String>` overloads accept several secrets and a custom tolerance. `examples/webhooks/KtorWebhook.kt` shows a Ktor server and `examples.ExamplesKt verify-webhook` runs the self-test.

## Testing

```bash
./gradlew ktlintCheck test build
```

Tests run offline against the fixtures in `tests/fixtures/` that are shared by every PaySafe SDK, with HTTP served by OkHttp's MockWebServer. The integration tests run only when `PAYSAFE_SECRET_KEY` holds a `paysafe_test_` key (and optionally `PAYSAFE_BASE_URL`); they refuse live keys and use the sandbox phone suffixes documented at https://paysafe.co.tz/docs/sandbox. Examples are compiled with the tests; see `examples/README.md`.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Report security issues as described in [SECURITY.md](SECURITY.md).

## License

[MIT](LICENSE)
