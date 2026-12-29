package su.nnedition.kord.api.module.player

import kotlinx.serialization.Serializable

@Serializable
data class PlayerResponse(
    val id: String, val userId: Long?, val username: String?,
    val client: String, val version: String, val platform: String, val device: String?,
    val createdAt: String, val lastSeenAt: String, val enabled: Boolean,
    val state: String, val trackId: Long?, val positionMs: Long?, val title: String?, val artist: String?,
)
