package su.nnedition.kord.api.module.player

import kotlinx.serialization.Serializable

@Serializable
data class RegisterPlayerRequest(
    val client: String, val version: String, val platform: String,
    val device: String? = null, val id: String? = null,
)
