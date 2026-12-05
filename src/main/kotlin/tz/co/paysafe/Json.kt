package tz.co.paysafe

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNamingStrategy
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** The shared kotlinx.serialization configuration: snake_case on the wire, unknown keys ignored, nulls omitted. */
public object Json {
    public val json: kotlinx.serialization.json.Json =
        kotlinx.serialization.json.Json {
            namingStrategy = JsonNamingStrategy.SnakeCase
            ignoreUnknownKeys = true
            explicitNulls = false
            coerceInputValues = true
            encodeDefaults = false
        }

    internal fun parseObjectOrNull(text: String): JsonObject? =
        try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }

    internal fun toPlain(element: JsonElement): Any? =
        when (element) {
            is JsonNull -> null
            is JsonPrimitive ->
                if (element.isString) {
                    element.content
                } else {
                    element.booleanOrNull ?: element.longOrNull ?: element.doubleOrNull ?: element.content
                }
            is JsonArray -> element.map { toPlain(it) }
            is JsonObject -> toPlainMap(element)
        }

    internal fun toPlainMap(obj: JsonObject): Map<String, Any?> = obj.mapValues { toPlain(it.value) }

    internal fun fromPlain(value: Any?): JsonElement =
        when (value) {
            null -> JsonNull
            is JsonElement -> value
            is String -> JsonPrimitive(value)
            is Boolean -> JsonPrimitive(value)
            is Number -> JsonPrimitive(value)
            is Map<*, *> -> JsonObject(value.entries.associate { (k, v) -> k.toString() to fromPlain(v) })
            is Iterable<*> -> JsonArray(value.map { fromPlain(it) })
            else -> JsonPrimitive(value.toString())
        }
}
