package tz.co.paysafe

import tz.co.paysafe.Support.long
import tz.co.paysafe.Support.obj
import tz.co.paysafe.Support.str
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebhooksTest {
    private val v = Support.fixture("webhook-vector")
    private val secret = v.str("secret")!!
    private val body = v.str("body")!!.toByteArray()
    private val tampered = v.str("tamperedBody")!!.toByteArray()
    private val header = v.str("header")!!
    private val now = v.long("nowValid")!!
    private val ts = v.long("timestamp")!!

    @Test
    fun documentedVectorVerifies() {
        assertTrue(Webhooks.verifySignature(secret, body, header, now = now))
        val legacy = "t=$ts,v1=${v.obj("legacy")!!.str("signature")}"
        assertTrue(Webhooks.verifySignature(v.obj("legacy")!!.str("secret")!!, body, legacy, now = now))
        assertFalse(Webhooks.verifySignature(secret, body, legacy, now = now))
    }

    @Test
    fun rejectsBadInputs() {
        assertFalse(Webhooks.verifySignature("paysafe_webhook_test_wrong", body, header, now = now))
        assertFalse(Webhooks.verifySignature(secret, tampered, header, now = now))
        assertFalse(Webhooks.verifySignature(secret, body, null, now = now))
        assertFalse(Webhooks.verifySignature(secret, body, "", now = now))
        assertFalse(Webhooks.verifySignature(secret, body, "v1=${v.str("signature")}", now = now))
        assertFalse(Webhooks.verifySignature(secret, body, "t=abc,v1=${v.str("signature")}", now = now))
        assertFalse(Webhooks.verifySignature(secret, body, "t=$ts", now = now))
        assertFalse(Webhooks.verifySignature(secret, body, header, now = v.long("nowExpired")!!))
        assertFalse(Webhooks.verifySignature(secret, body, header, now = v.long("nowFuture")!!))
        assertTrue(Webhooks.verifySignature(secret, body, header, tolerance = 1000, now = v.long("nowExpired")!!))
    }

    @Test
    fun rotationAndSecretLists() {
        assertTrue(Webhooks.verifySignature(secret, body, v.obj("rotation")!!.str("header")!!, now = now))
        val second = "t=$ts,v1=${v.obj("secondSecret")!!.str("signature")}"
        assertTrue(Webhooks.verifySignature(listOf(secret, v.obj("secondSecret")!!.str("secret")!!), body, second, now = now))
        assertFalse(Webhooks.verifySignature(secret, body, second, now = now))
    }

    @Test
    fun constructEventReturnsTypedEvent() {
        val e = Webhooks.constructEvent(secret, body, header, now = now)
        assertEquals("evt_01J7A9R5VKM4N5P6R7S8T9V0B6", e.id)
        assertEquals("payment.succeeded", e.type)
        assertFalse(e.livemode)
        assertEquals("pay_01J7A9Q0K3M4N5P6R7S8T9V0W1", e.payment()!!.id)
        assertEquals("succeeded", e.payment()!!.status)
        assertNull(e.refund())
    }

    @Test
    fun constructEventThrowsWithReasonAndWithoutSecret() {
        val mismatch = assertFailsWith<SignatureVerificationException> { Webhooks.constructEvent(secret, tampered, header, now = now) }
        assertEquals(SignatureVerificationException.SIGNATURE_MISMATCH, mismatch.reason)
        assertFalse(mismatch.message!!.contains(secret))
        assertFalse(mismatch.message!!.contains(v.str("signature")!!))
        val expired =
            assertFailsWith<SignatureVerificationException> { Webhooks.constructEvent(secret, body, header, now = v.long("nowExpired")!!) }
        assertEquals(SignatureVerificationException.TIMESTAMP_OUTSIDE_TOLERANCE, expired.reason)
        val list = "[1,2,3]".toByteArray()
        val payload =
            assertFailsWith<SignatureVerificationException> {
                Webhooks.constructEvent(
                    secret,
                    list,
                    Webhooks.sign(secret, list, ts),
                    now = now,
                )
            }
        assertEquals(SignatureVerificationException.INVALID_PAYLOAD, payload.reason)
        assertEquals(header, Webhooks.sign(secret, body, ts))
    }
}
