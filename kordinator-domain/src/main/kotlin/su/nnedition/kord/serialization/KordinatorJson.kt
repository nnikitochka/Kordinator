package su.nnedition.kord.serialization

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Явные значения по умолчанию и null сохраняют существующую структуру HTTP- и хранимого JSON. */
object KordinatorJson {
    val api = Json { encodeDefaults = true }
    val storage = Json(api) { ignoreUnknownKeys = true }

    inline fun <reified T> storageEncodeOrNull(value: T): String? =
        runCatching { storage.encodeToString(value) }.getOrNull()

    inline fun <reified T> storageDecodeOrNull(json: String): T? =
        runCatching { storage.decodeFromString<T>(json) }.getOrNull()
}
