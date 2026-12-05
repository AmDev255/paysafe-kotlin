package tz.co.paysafe.resources

import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import tz.co.paysafe.CreateWebhookEndpointParams
import tz.co.paysafe.Event
import tz.co.paysafe.InvalidRequestException
import tz.co.paysafe.Json
import tz.co.paysafe.PaySafe
import tz.co.paysafe.RequestOptions
import tz.co.paysafe.UpdateWebhookEndpointParams
import tz.co.paysafe.Validate
import tz.co.paysafe.WebhookEndpoint

public class WebhookEndpoints internal constructor(private val client: PaySafe) {
    private fun validateEvents(events: List<String>?) {
        if (events == null) return
        if (events.isEmpty()) throw InvalidRequestException("events must be a non-empty list of event types or [\"*\"]", "events")
        for (e in events) if (e != "*" && e !in Event.TYPES) throw InvalidRequestException("Unknown event type $e", "events")
    }

    /** Every endpoint of the project; the API does not paginate this resource. */
    public fun listBlocking(options: RequestOptions? = null): List<WebhookEndpoint> {
        val response = client.send("GET", Resources.path("webhook-endpoints"), emptyMap(), null, options)
        val data = response.jsonObject()?.get("data") as? JsonArray ?: return emptyList()
        return data.mapNotNull {
            (it as? JsonObject)?.let {
                    obj ->
                Json.json.decodeFromJsonElement(WebhookEndpoint.serializer(), obj).also { m -> m.lastResponse = response }
            }
        }
    }

    public suspend fun list(options: RequestOptions? = null): List<WebhookEndpoint> =
        withContext(
            client.dispatcher,
        ) { listBlocking(options) }

    /** Registers an endpoint. The signing secret is only returned here; store it immediately. */
    public fun createBlocking(
        params: CreateWebhookEndpointParams,
        options: RequestOptions? = null,
    ): WebhookEndpoint {
        Validate.required(params.url, "url")
        Validate.url(params.url, "url", 500)
        Validate.string(params.description, "description", 0, 255)
        validateEvents(params.events)
        return Resources.decode(
            client.send("POST", Resources.path("webhook-endpoints"), emptyMap(), Resources.encode(params), options),
            WebhookEndpoint.serializer(),
        )
    }

    public suspend fun create(
        params: CreateWebhookEndpointParams,
        options: RequestOptions? = null,
    ): WebhookEndpoint =
        withContext(
            client.dispatcher,
        ) {
            createBlocking(params, options)
        }

    public fun getBlocking(
        id: String,
        options: RequestOptions? = null,
    ): WebhookEndpoint =
        Resources.decode(
            client.send("GET", Resources.path("webhook-endpoints", Validate.id(id)), emptyMap(), null, options),
            WebhookEndpoint.serializer(),
        )

    public suspend fun get(
        id: String,
        options: RequestOptions? = null,
    ): WebhookEndpoint =
        withContext(client.dispatcher) {
            getBlocking(id, options)
        }

    public fun updateBlocking(
        id: String,
        params: UpdateWebhookEndpointParams,
        options: RequestOptions? = null,
    ): WebhookEndpoint {
        Validate.url(params.url, "url", 500)
        Validate.string(params.description, "description", 0, 255)
        Validate.enum(params.status, "status", listOf("ENABLED", "DISABLED"))
        validateEvents(params.events)
        return Resources.decode(
            client.send("PATCH", Resources.path("webhook-endpoints", Validate.id(id)), emptyMap(), Resources.encode(params), options),
            WebhookEndpoint.serializer(),
        )
    }

    public suspend fun update(
        id: String,
        params: UpdateWebhookEndpointParams,
        options: RequestOptions? = null,
    ): WebhookEndpoint =
        withContext(
            client.dispatcher,
        ) {
            updateBlocking(id, params, options)
        }

    public fun deleteBlocking(
        id: String,
        options: RequestOptions? = null,
    ) {
        client.send("DELETE", Resources.path("webhook-endpoints", Validate.id(id)), emptyMap(), null, options)
    }

    public suspend fun delete(
        id: String,
        options: RequestOptions? = null,
    ): Unit =
        withContext(client.dispatcher) {
            deleteBlocking(id, options)
        }
}
