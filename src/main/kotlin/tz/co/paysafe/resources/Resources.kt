package tz.co.paysafe.resources

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import tz.co.paysafe.ApiException
import tz.co.paysafe.ApiResponse
import tz.co.paysafe.Json
import tz.co.paysafe.Model
import tz.co.paysafe.PaySafe
import tz.co.paysafe.PollingTimeoutException
import tz.co.paysafe.WaitOptions
import java.net.URLEncoder
import java.time.Duration

internal object Resources {
    private val MIN_INTERVAL = Duration.ofMillis(500)
    private val SLOW_AFTER = Duration.ofSeconds(30)
    private val SLOW_INTERVAL = Duration.ofSeconds(5)

    fun path(vararg segments: String): String =
        "/v1" +
            segments.joinToString("") {
                "/" + URLEncoder.encode(it, Charsets.UTF_8).replace("+", "%20")
            }

    fun <T : Model> decode(
        response: ApiResponse,
        serializer: KSerializer<T>,
    ): T {
        val model =
            try {
                Json.json.decodeFromString(serializer, response.bodyAsString())
            } catch (e: SerializationException) {
                throw ApiException(
                    response.status,
                    "invalid_json",
                    "The API returned a body this SDK could not parse: ${e.message}",
                    response.requestId,
                    headers = response.headers,
                )
            } catch (e: IllegalArgumentException) {
                throw ApiException(
                    response.status,
                    "invalid_json",
                    "The API returned a body this SDK could not parse: ${e.message}",
                    response.requestId,
                    headers = response.headers,
                )
            }
        model.lastResponse = response
        return model
    }

    inline fun <reified T> encode(params: T): ByteArray =
        Json.json.encodeToString(
            kotlinx.serialization.serializer<T>(),
            params,
        ).toByteArray(Charsets.UTF_8)

    fun query(
        limit: Int?,
        cursor: String?,
        vararg extra: Pair<String, String?>,
    ): Map<String, String?> {
        tz.co.paysafe.Validate.limit(limit)
        tz.co.paysafe.Validate.cursor(cursor)
        val q = LinkedHashMap<String, String?>()
        limit?.let { q["limit"] = it.toString() }
        cursor?.let { q["cursor"] = it }
        for ((k, v) in extra) if (!v.isNullOrEmpty()) q[k] = v
        return q
    }

    fun <T : Model> poll(
        client: PaySafe,
        fetch: () -> T,
        status: (T) -> String,
        terminal: (T) -> Boolean,
        defaultInterval: Duration,
        defaultTimeout: Duration,
        options: WaitOptions?,
        what: String,
    ): T {
        val o = options ?: WaitOptions()
        var interval = o.interval ?: defaultInterval
        if (interval < MIN_INTERVAL) interval = MIN_INTERVAL
        val timeout = o.timeout ?: defaultTimeout
        var waited = Duration.ZERO
        var last: String? = null
        var first = true
        while (true) {
            val obj = fetch()
            val s = status(obj)
            if (o.onUpdate != null && (first || s != last)) o.onUpdate.invoke(s)
            first = false
            last = s
            if (terminal(obj)) return obj
            if (o.shouldStop?.invoke() == true) throw PollingTimeoutException("Polling for $what was cancelled", obj)
            if (waited >= timeout) throw PollingTimeoutException("$what did not reach a terminal state within $timeout", obj)
            var delay = interval
            if (waited >= SLOW_AFTER && delay < SLOW_INTERVAL) delay = SLOW_INTERVAL
            val remaining = timeout - waited
            if (delay > remaining) delay = remaining
            client.pause(delay)
            waited += delay
        }
    }
}
