// Ktor route for PaySafe webhooks. Reviewed, not compiled in this repository (Ktor is not a dependency).
// Dependencies: io.ktor:ktor-server-core, io.ktor:ktor-server-netty
package com.example.payments

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import tz.co.paysafe.SignatureVerificationException
import tz.co.paysafe.Webhooks
import java.util.Collections

fun main() {
    val secret = System.getenv("PAYSAFE_WEBHOOK_SECRET")
    val seen = Collections.synchronizedSet(HashSet<String>())
    embeddedServer(Netty, port = 8080) {
        routing {
            post("/paysafe/webhook") {
                val rawBody = call.receive<ByteArray>() // exact bytes, never the parsed JSON
                val event = try {
                    Webhooks.constructEvent(secret, rawBody, call.request.header(Webhooks.SIGNATURE_HEADER))
                } catch (e: SignatureVerificationException) {
                    call.respondText("invalid signature: ${e.reason}", status = HttpStatusCode.BadRequest)
                    return@post
                }
                if (!seen.add(event.id)) {
                    call.respondText("duplicate")
                    return@post
                }
                when (event.type) {
                    "payment.succeeded" -> event.payment()?.let { println("paid ${it.id} ${it.amount}") } // mark the order paid
                    "payment.failed", "payment.expired" -> println("not paid: ${event.type}")
                    else -> println("ignored ${event.type}")
                }
                call.respondText("ok")
            }
        }
    }.start(wait = true)
}
