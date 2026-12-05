package tz.co.paysafe

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** One page of a cursor-paginated list. Iterate it for its items; [autoPagingSequence] walks every page. */
public class Page<T : Model> internal constructor(
    public val data: List<T>,
    public val hasMore: Boolean,
    public val nextCursor: String?,
    public val lastResponse: ApiResponse,
    private val next: ((String) -> Page<T>)?,
) : Iterable<T> {
    public val size: Int get() = data.size

    override fun iterator(): Iterator<T> = data.iterator()

    /** The following page, or null when this was the last one. Blocking. */
    public fun nextPage(): Page<T>? = if (!hasMore || nextCursor == null || next == null) null else next.invoke(nextCursor)

    /** Every item on this page and all following pages, fetched lazily. Blocking as it iterates. */
    public fun autoPagingSequence(): Sequence<T> =
        sequence {
            var page: Page<T>? = this@Page
            while (page != null) {
                yieldAll(page.data)
                page = page.nextPage()
            }
        }

    internal companion object {
        fun <T : Model> fromResponse(
            response: ApiResponse,
            serializer: KSerializer<T>,
            next: ((String) -> Page<T>)?,
        ): Page<T> {
            val root = response.jsonObject()
            val items =
                (root?.get("data") as? JsonArray)?.mapNotNull { element ->
                    (element as? JsonObject)?.let {
                        Json.json.decodeFromJsonElement(serializer, it).also {
                                m ->
                            m.lastResponse = response
                        }
                    }
                } ?: emptyList()
            val hasMore = (root?.get("has_more") as? JsonPrimitive)?.booleanOrNull ?: false
            val cursor = (root?.get("next_cursor") as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            return Page(items, hasMore, cursor, response, next)
        }
    }
}
