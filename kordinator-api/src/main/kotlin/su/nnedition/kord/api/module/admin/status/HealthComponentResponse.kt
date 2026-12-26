package su.nnedition.kord.api.module.admin.status

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class HealthComponentResponse(
    val name: String,
    val status: String,
    val details: Map<String, JsonElement> = emptyMap(),
    val components: List<HealthComponentResponse> = emptyList(),
)
