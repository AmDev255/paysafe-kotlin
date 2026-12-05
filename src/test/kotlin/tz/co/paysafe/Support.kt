package tz.co.paysafe

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import java.io.File
import java.time.Duration
import java.util.concurrent.TimeUnit

object Support {
    const val TEST_KEY = "paysafe_test_9f2Kx7Qm3Rt8Vw2Yz5Ab1Cd4Ef6Gh9Jk"
    const val REQUEST_ID = "req_01J7A9Q0K3M4N5P6R7S8T9V0W1"

    fun fixture(name: String): JsonObject = Json.json.parseToJsonElement(File("tests/fixtures/$name.json").readText()).jsonObject

    /** The first 2xx response of an operation fixture. */
    fun successOf(fixture: JsonObject): Triple<Int, JsonElement, Map<String, String>> {
        val responses = fixture["responses"]!!.jsonObject
        val code = responses.keys.first { it.startsWith("2") }
        val r = responses[code]!!.jsonObject
        return Triple(code.toInt(), r["body"] ?: JsonNull, headerMap(r["headers"]))
    }

    fun headerMap(node: JsonElement?): Map<String, String> =
        (node as? JsonObject)?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap()

    fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

    fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

    fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

    class Sleeps {
        val durations = mutableListOf<Duration>()

        fun total(): Duration = durations.fold(Duration.ZERO) { a, b -> a + b }
    }

    class Harness(val client: PaySafe, val server: MockWebServer, val sleeps: Sleeps) : AutoCloseable {
        fun enqueueJson(
            status: Int,
            body: JsonElement?,
            headers: Map<String, String> = emptyMap(),
        ): Harness {
            val r = MockResponse().setResponseCode(status)
            if (body != null && body !is JsonNull) {
                r.setBody(body.toString())
                if (headers.keys.none { it.equals("Content-Type", true) }) r.addHeader("Content-Type", "application/json")
            }
            if (headers.keys.none { it.equals("X-Request-ID", true) }) r.addHeader("X-Request-ID", REQUEST_ID)
            headers.forEach { (k, v) -> r.addHeader(k, v) }
            server.enqueue(r)
            return this
        }

        fun enqueueJson(
            status: Int,
            body: String,
            headers: Map<String, String> = emptyMap(),
        ): Harness = enqueueJson(status, Json.json.parseToJsonElement(body), headers)

        fun enqueueRaw(
            status: Int,
            body: String,
            headers: Map<String, String> = emptyMap(),
        ): Harness {
            val r = MockResponse().setResponseCode(status).setBody(body)
            if (headers.keys.none { it.equals("X-Request-ID", true) }) r.addHeader("X-Request-ID", REQUEST_ID)
            headers.forEach { (k, v) -> r.addHeader(k, v) }
            server.enqueue(r)
            return this
        }

        fun enqueueDisconnect(): Harness {
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
            return this
        }

        fun enqueueHang(): Harness {
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            return this
        }

        fun takeRequest(): RecordedRequest = server.takeRequest(5, TimeUnit.SECONDS) ?: error("no request was sent")

        override fun close() = server.shutdown()
    }

    fun client(
        maxRetries: Int = 4,
        timeout: Duration = Duration.ofSeconds(30),
        configure: PaySafe.Config.() -> Unit = {},
    ): Harness {
        val server = MockWebServer()
        server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
        val sleeps = Sleeps()
        val client =
            PaySafe.Config().apply {
                apiKey = TEST_KEY
                baseUrl = server.url("/").toString().trimEnd('/')
                this.maxRetries = maxRetries
                this.timeout = timeout
                okHttpClient = OkHttpClient.Builder().build()
                sleeper = { sleeps.durations.add(it) }
                random = { 0.5 }
                configure()
            }.build()
        return Harness(client, server, sleeps)
    }
}
