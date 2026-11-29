package su.nnedition.kord.api.module.playlist

import kotlinx.serialization.Serializable

@Serializable
data class PlaylistTrackResponse(
    val id: Long,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationSeconds: Int,
)
