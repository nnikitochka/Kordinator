package su.nnedition.kord.api.module.playlist

import kotlinx.serialization.Serializable

@Serializable
data class SetPlaylistReadersRequest(
    val userIds: List<Long>,
)
