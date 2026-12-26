package su.nnedition.kord.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** Хранение отдельных значений тега ARTIST в JSON. Скалярный столбец artist остаётся без изменений. */
object ArtistNames {
    fun encode(names: List<String>): String = JsonArray(
        names.map(String::trim).filter(String::isNotEmpty).distinct().map { JsonPrimitive(it) },
    ).toString()

    fun decode(value: String?, legacyArtist: String? = null): List<String> {
        val parsed = try {
            value?.let(Json::parseToJsonElement)?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                ?.distinct()
                .orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        return parsed.ifEmpty { listOfNotNull(legacyArtist?.trim()?.takeIf(String::isNotEmpty)) }
    }
}
