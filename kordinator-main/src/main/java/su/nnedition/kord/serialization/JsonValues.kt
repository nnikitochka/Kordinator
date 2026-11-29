package su.nnedition.kord.serialization

import kotlinx.serialization.json.*
import java.nio.file.Path

internal fun Any?.toJsonValue(): JsonElement = when (this) {
    null -> JsonNull
    is JsonElement -> this
    is String -> JsonPrimitive(this)
    is Boolean -> JsonPrimitive(this)
    is Number -> JsonPrimitive(this)
    is Map<*, *> -> JsonObject(entries.associate { (key, value) -> require(key is String); key to value.toJsonValue() })
    is Iterable<*> -> JsonArray(map { it.toJsonValue() })
    is Array<*> -> JsonArray(map { it.toJsonValue() })
    is Path -> JsonPrimitive(toString())
    else -> error("Unsupported JSON value: ${this::class.qualifiedName}")
}

internal fun JsonElement.toPlainValue(): Any? = when (this) {
    is JsonObject -> mapValues { (_, value) -> value.toPlainValue() }
    is JsonArray -> map { it.toPlainValue() }
    JsonNull -> null
    is JsonPrimitive -> if (isString) content else booleanOrNull ?: longOrNull ?: doubleOrNull ?: content
}
