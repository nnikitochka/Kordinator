package su.nnedition.kord.serialization

import kotlinx.serialization.json.Json

/** Явные значения по умолчанию и null сохраняют существующую структуру HTTP- и хранимого JSON. */
object KordinatorJson {
    val api = Json { encodeDefaults = true }
    val storage = Json(api) { ignoreUnknownKeys = true }
}
