package tz.co.paysafe

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.time.Duration
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Runs against the real sandbox when PAYSAFE_SECRET_KEY holds a paysafe_test_ key. Never uses a live key. */
@EnabledIfEnvironmentVariable(named = "PAYSAFE_SECRET_KEY", matches = "paysafe_test_.*")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class IntegrationTest {
    private lateinit var client: PaySafe

    @BeforeAll
    fun setUp() {
        client = PaySafe.fromEnvironment()
        assertEquals(Environment.TEST, client.environment)
    }

    private fun token() = UUID.randomUUID().toString().take(8)

    @Test
    fun balanceAndTransactions(): Unit =
        runBlocking {
            val b = client.balance.get()
            assertFalse(b.livemode)
            assertNotNull(b.lastResponse?.requestId)
            assertTrue(client.balance.transactions(ListParams(limit = 5)).size <= 5)
        }

    @Test
    fun paymentLifecycle(): Unit =
        runBlocking {
            val p = client.payments.create(CreatePaymentParams(10000, CustomerParams("+255712340000"), reference = "sdk-kotlin-${token()}"))
            assertEquals(202, p.lastResponse?.status)
            val done = client.payments.waitForTerminal(p.id, WaitOptions(timeout = Duration.ofSeconds(60)))
            assertEquals("succeeded", done.status)
            val declined = client.payments.create(CreatePaymentParams(10000, CustomerParams("+255712341111")))
            val failed = client.payments.waitForTerminal(declined.id, WaitOptions(timeout = Duration.ofSeconds(60)))
            assertEquals("failed", failed.status)
            assertEquals("customer_declined", failed.failure?.code)
            assertTrue(client.payments.list(ListPaymentsParams(limit = 3)).size > 0)
            assertEquals(p.id, client.payments.get(p.id).id)
            assertFailsWith<InvalidStateException> { client.payments.cancel(p.id) }
        }

    @Test
    fun validationAndNotFound(): Unit =
        runBlocking {
            assertFailsWith<ValidationException> {
                client.request(
                    "POST",
                    "/v1/payments",
                    body = """{"amount":5}""".toByteArray(),
                    options = RequestOptions.idempotencyKey("sdk-kotlin-bad-${token()}"),
                )
            }
            assertFailsWith<NotFoundException> { client.payments.get("pay_00000000000000000000000000") }
        }

    @Test
    fun webhookEndpointRoundTrip(): Unit =
        runBlocking {
            val created =
                client.webhookEndpoints.create(
                    CreateWebhookEndpointParams("https://example.com/paysafe/${token()}", events = listOf("payment.succeeded")),
                )
            assertTrue(created.secret!!.startsWith("paysafe_webhook_"))
            assertEquals("DISABLED", client.webhookEndpoints.update(created.id, UpdateWebhookEndpointParams(status = "DISABLED")).status)
            assertTrue(client.webhookEndpoints.list().any { it.id == created.id })
            client.webhookEndpoints.delete(created.id)
            assertFailsWith<NotFoundException> { client.webhookEndpoints.get(created.id) }
        }

    @Test
    fun eventsAndCustomers(): Unit =
        runBlocking {
            for (e in client.events.list(ListEventsParams(limit = 2))) assertEquals(e.id, client.events.get(e.id).id)
            for (c in client.customers.list(ListCustomersParams(limit = 2))) assertEquals(c.id, client.customers.get(c.id).id)
        }
}
