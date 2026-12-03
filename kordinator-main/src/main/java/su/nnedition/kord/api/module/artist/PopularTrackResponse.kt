package su.nnedition.kord.api.module.artist

import kotlinx.serialization.Serializable

@Serializable
data class PopularTrackResponse(
    val trackId: Long,
    val title: String,
    val artist: String?,
    val album: String?,
    val completedListens: Long,
)
