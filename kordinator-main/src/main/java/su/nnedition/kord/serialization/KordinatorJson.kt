package su.nnedition.kord.serialization

import kotlinx.serialization.json.Json

/** Explicit defaults and nulls keep the existing HTTP and persisted JSON shapes. */
object KordinatorJson {
    val api = Json { encodeDefaults = true }
    val storage = Json(api) { ignoreUnknownKeys = true }
}
