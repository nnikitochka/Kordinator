package su.nnedition.kord.api.module.playlist

import kotlinx.serialization.Serializable

@Serializable
data class PlaylistReadersResponse(
    val userIds: List<Long>,
)
