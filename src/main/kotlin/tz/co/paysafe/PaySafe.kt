package tz.co.paysafe

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import tz.co.paysafe.resources.Balance
import tz.co.paysafe.resources.ControlNumbers
import tz.co.paysafe.resources.Customers
import tz.co.paysafe.resources.Events
import tz.co.paysafe.resources.PaymentLinks
import tz.co.paysafe.resources.Payments
import tz.co.paysafe.resources.Refunds
import tz.co.paysafe.resources.Topups
import tz.co.paysafe.resources.Transfers
import tz.co.paysafe.resources.WebhookEndpoints
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URISyntaxException
import java.net.URLEncoder
import java.time.Duration
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.TimeUnit

/** Sandbox or production, derived from the key prefix. */
public enum class Environment { TEST, LIVE }

/** Client for one PaySafe project in one environment. Thread-safe. */
public class PaySafe private constructor(private val config: Config) {
    public companion object {
        public const val VERSION: String = "0.1.0"
        public const val DEFAULT_BASE_URL: String = "https://api.paysafe.co.tz"
        public val DEFAULT_TIMEOUT: Duration = Duration.ofSeconds(30)
        public const val DEFAULT_MAX_RETRIES: Int = 4
        public const val MAX_RESPONSE_BYTES: Long = 16L * 1024 * 1024
        private val INITIAL_BACKOFF = Duration.ofMillis(500)
        private val MAX_BACKOFF = Duration.ofSeconds(8)
        private val IN_PROGRESS_SLEEP = Duration.ofSeconds(1)
        private val JSON = "application/json".toMediaType()

        /** A client with the key from PAYSAFE_SECRET_KEY and default options. */
        public fun fromEnvironment(): PaySafe = Config().build()
    }

    /** Builder for [PaySafe]. Every option has a sensible default. */
    public class Config {
        /** Secret key. Defaults to PAYSAFE_SECRET_KEY. */
        public var apiKey: String? = null

        /** Defaults to PAYSAFE_BASE_URL, then https://api.paysafe.co.tz. */
        public var baseUrl: String? = null

        /** Per-attempt timeout (default 30 s). */
        public var timeout: Duration = DEFAULT_TIMEOUT

        /** Retries after the first attempt (default 4, so 5 attempts). */
        public var maxRetries: Int = DEFAULT_MAX_RETRIES

        /** Value for the PaySafe-Version header. */
        public var apiVersion: String? = null

        /** Your own OkHttpClient; redirects are disabled on a copy of it. */
        public var okHttpClient: OkHttpClient? = null

        /** Receives one record per attempt; never contains the key or bodies. */
        public var logger: ((LogRecord) -> Unit)? = null
        public var userAgentSuffix: String? = null

        /** Allow a plain-http base URL for a non-loopback host. */
        public var allowInsecureHttp: Boolean = false

        /** Dispatcher used by the suspend functions. */
        public var dispatcher: CoroutineDispatcher = Dispatchers.IO

        /** Test hook: replaces Thread.sleep between attempts and polls. */
        public var sleeper: (Duration) -> Unit = { Thread.sleep(it.toMillis()) }

        /** Test hook: source of jitter. */
        public var random: () -> Double = { ThreadLocalRandom.current().nextDouble() }

        internal lateinit var resolvedKey: String
        internal lateinit var resolvedBaseUrl: String
        internal lateinit var userAgent: String
        internal lateinit var environment: Environment
        internal lateinit var http: OkHttpClient

        public fun build(): PaySafe {
            val key = apiKey ?: System.getenv("PAYSAFE_SECRET_KEY")
            if (key.isNullOrEmpty()) throw ConfigurationException("No API key given and PAYSAFE_SECRET_KEY is not set")
            if (!Regex("[A-Za-z0-9_]+").matches(key)) throw ConfigurationException("API key contains invalid characters")
            environment =
                when {
                    key.startsWith("paysafe_test_") -> Environment.TEST
                    key.startsWith("paysafe_live_") -> Environment.LIVE
                    else -> throw ConfigurationException("API key must start with paysafe_test_ or paysafe_live_")
                }
            resolvedKey = key
            var url = baseUrl ?: System.getenv("PAYSAFE_BASE_URL")?.takeIf { it.isNotEmpty() } ?: DEFAULT_BASE_URL
            if (url.any {
                    it.isWhitespace()
                } || Validate.hasControl(url, false)
            ) {
                throw ConfigurationException("baseUrl contains whitespace or control characters")
            }
            url = url.trimEnd('/').removeSuffix("/v1")
            val parsed =
                try {
                    URI(url)
                } catch (e: URISyntaxException) {
                    throw ConfigurationException("baseUrl must be an absolute URL")
                }
            if (parsed.scheme == null || parsed.host == null || parsed.userInfo != null || parsed.query != null || parsed.fragment != null) {
                throw ConfigurationException("baseUrl must be an absolute URL without credentials, query or fragment")
            }
            val scheme = parsed.scheme.lowercase()
            if (scheme != "https" && !(scheme == "http" && (allowInsecureHttp || Validate.isLoopback(parsed.host)))) {
                throw ConfigurationException("baseUrl must use https (plain http is only allowed for localhost or with allowInsecureHttp)")
            }
            resolvedBaseUrl = url
            if (timeout.isZero || timeout.isNegative) throw ConfigurationException("timeout must be positive")
            if (maxRetries < 0) throw ConfigurationException("maxRetries must be zero or more")
            userAgentSuffix?.let {
                if (Validate.hasControl(
                        it,
                        false,
                    )
                ) {
                    throw ConfigurationException("userAgentSuffix contains control characters")
                }
            }
            userAgent = "paysafe-kotlin/$VERSION (Kotlin ${KotlinVersion.CURRENT}; Java ${System.getProperty("java.version")})" + (
                userAgentSuffix?.let {
                    " $it"
                } ?: ""
            )
            http =
                (okHttpClient?.newBuilder() ?: OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS))
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .callTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS)
                    .build()
            return PaySafe(this)
        }
    }

    public val environment: Environment = config.environment
    internal val dispatcher: CoroutineDispatcher = config.dispatcher
    public val payments: Payments = Payments(this)
    public val paymentLinks: PaymentLinks = PaymentLinks(this)
    public val controlNumbers: ControlNumbers = ControlNumbers(this)
    public val refunds: Refunds = Refunds(this)
    public val topups: Topups = Topups(this)
    public val balance: Balance = Balance(this)
    public val customers: Customers = Customers(this)
    public val transfers: Transfers = Transfers(this)
    public val webhookEndpoints: WebhookEndpoints = WebhookEndpoints(this)
    public val events: Events = Events(this)

    /** Sleeper used by the polling helpers. */
    internal fun pause(duration: Duration): Unit = config.sleeper(duration)

    /** Low-level escape hatch: any method and path under /v1 with the decoded response. Blocking. */
    public fun request(
        method: String,
        path: String,
        query: Map<String, String?> = emptyMap(),
        body: ByteArray? = null,
        options: RequestOptions? = null,
    ): ApiResponse = send(method.uppercase(), "/" + path.trimStart('/'), query, body, options)

    internal fun send(
        method: String,
        path: String,
        query: Map<String, String?>,
        body: ByteArray?,
        options: RequestOptions?,
    ): ApiResponse {
        val opts = RequestOptions.orDefault(options)
        val target = StringBuilder(config.resolvedBaseUrl).append(path)
        var first = true
        for ((key, value) in query) {
            if (value == null) continue
            Validate.queryValue(key, value)
            target.append(if (first) '?' else '&').append(encode(key)).append('=').append(encode(value))
            first = false
        }
        body?.let(Validate::bodySize)
        val retryable = method == "GET" || method == "DELETE" || method == "PATCH" || opts.idempotencyKey != null
        val maxAttempts = 1 + (opts.maxRetries ?: config.maxRetries)
        var attempt = 0
        while (true) {
            attempt++
            val started = System.nanoTime()
            val response =
                try {
                    sendOnce(method, target.toString(), body, opts)
                } catch (e: ApiConnectionException) {
                    log(method, path, null, attempt, started, null, e.message)
                    if (!retryable || attempt >= maxAttempts || e is ResponseTooLargeException) throw e
                    config.sleeper(backoff(attempt))
                    continue
                }
            log(method, path, response.status, attempt, started, response.requestId, null)
            if (response.status < 300) return response
            if (response.status < 400) {
                throw ApiException(
                    response.status,
                    "unexpected_redirect",
                    "The API answered with a redirect, which this SDK never follows",
                    response.requestId,
                    headers = response.headers,
                )
            }
            val error = ErrorMapper.fromResponse(response)
            val delay = retryDelay(error, retryable, attempt)
            if (delay == null || attempt >= maxAttempts) throw error
            config.sleeper(delay)
        }
    }

    private fun retryDelay(
        error: ApiException,
        retryable: Boolean,
        attempt: Int,
    ): Duration? =
        when {
            error.code == "idempotency_in_progress" -> IN_PROGRESS_SLEEP
            error.status == 429 || error.status == 503 -> error.retryAfter?.let { Duration.ofSeconds(it.toLong()) } ?: backoff(attempt)
            error.status >= 500 && error.code != "provider_error" && retryable -> backoff(attempt)
            else -> null
        }

    private fun backoff(attempt: Int): Duration {
        val ceiling = minOf(MAX_BACKOFF.toMillis(), INITIAL_BACKOFF.toMillis() shl minOf(attempt - 1, 20))
        return Duration.ofMillis((config.random() * (ceiling + 1)).toLong())
    }

    private fun sendOnce(
        method: String,
        target: String,
        body: ByteArray?,
        opts: RequestOptions,
    ): ApiResponse {
        val builder =
            Request.Builder().url(target)
                .header("Authorization", "Bearer ${config.resolvedKey}")
                .header("Accept", "application/json")
                .header("User-Agent", config.userAgent)
        config.apiVersion?.let { builder.header("PaySafe-Version", it) }
        opts.idempotencyKey?.let { builder.header("Idempotency-Key", it) }
        opts.requestId?.let { builder.header("X-Request-ID", it) }
        opts.headers.forEach { (k, v) -> builder.header(k, v) }
        builder.method(method, body?.toRequestBody(JSON))
        val client = opts.timeout?.let { config.http.newBuilder().callTimeout(it.toMillis(), TimeUnit.MILLISECONDS).build() } ?: config.http
        val response =
            try {
                client.newCall(builder.build()).execute()
            } catch (e: SocketTimeoutException) {
                throw ApiTimeoutException("Request to PaySafe timed out: ${e.message}", e)
            } catch (e: InterruptedIOException) {
                throw ApiTimeoutException("Request to PaySafe timed out: ${e.message}", e)
            } catch (e: IOException) {
                throw ApiConnectionException("Could not reach PaySafe: ${e.message}", e)
            }
        response.use { r ->
            val length = r.body?.contentLength() ?: -1
            if (length > MAX_RESPONSE_BYTES) throw ResponseTooLargeException()
            val bytes =
                r.body?.source()?.let { source ->
                    val buffer = okio.Buffer()
                    var total = 0L
                    while (true) {
                        val read = source.read(buffer, 65536)
                        if (read == -1L) break
                        total += read
                        if (total > MAX_RESPONSE_BYTES) throw ResponseTooLargeException()
                    }
                    buffer.readByteArray()
                } ?: ByteArray(0)
            val headers = r.headers.names().associate { it.lowercase() to r.headers.values(it).joinToString(", ") }
            return ApiResponse(r.code, headers, bytes, opts.idempotencyKey)
        }
    }

    private fun encode(s: String): String = URLEncoder.encode(s, Charsets.UTF_8).replace("+", "%20")

    private fun log(
        method: String,
        path: String,
        status: Int?,
        attempt: Int,
        startedNanos: Long,
        requestId: String?,
        error: String?,
    ) {
        config.logger?.invoke(
            LogRecord(method, path, status, attempt, Duration.ofNanos(System.nanoTime() - startedNanos), requestId, error),
        )
    }
}
