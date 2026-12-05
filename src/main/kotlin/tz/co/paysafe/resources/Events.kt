package tz.co.paysafe.resources

import kotlinx.coroutines.withContext
import tz.co.paysafe.Event
import tz.co.paysafe.ListEventsParams
import tz.co.paysafe.Page
import tz.co.paysafe.PaySafe
import tz.co.paysafe.RequestOptions
import tz.co.paysafe.Validate

public class Events internal constructor(private val client: PaySafe) {
    public fun listBlocking(
        params: ListEventsParams = ListEventsParams(),
        options: RequestOptions? = null,
    ): Page<Event> {
        Validate.enum(params.type, "type", Event.TYPES)
        Validate.dateString(params.from, "from")
        Validate.dateString(params.to, "to")
        params.resourceId?.let { Validate.id(it, "resourceId") }
        val q =
            Resources.query(
                params.limit,
                params.cursor,
                "type" to params.type,
                "from" to params.from,
                "to" to params.to,
                "resourceId" to params.resourceId,
            )
        val response = client.send("GET", Resources.path("events"), q, null, options)
        return Page.fromResponse(response, Event.serializer()) { cursor -> listBlocking(params.copy(cursor = cursor), options) }
    }

    public suspend fun list(
        params: ListEventsParams = ListEventsParams(),
        options: RequestOptions? = null,
    ): Page<Event> =
        withContext(
            client.dispatcher,
        ) {
            listBlocking(params, options)
        }

    /** The event plus every delivery attempt to your endpoints. */
    public fun getBlocking(
        id: String,
        options: RequestOptions? = null,
    ): Event =
        Resources.decode(client.send("GET", Resources.path("events", Validate.id(id)), emptyMap(), null, options), Event.serializer())

    public suspend fun get(
        id: String,
        options: RequestOptions? = null,
    ): Event = withContext(client.dispatcher) { getBlocking(id, options) }
}
