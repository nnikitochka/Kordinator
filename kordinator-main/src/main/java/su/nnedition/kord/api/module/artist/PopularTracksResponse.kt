package su.nnedition.kord.api.module.artist

import kotlinx.serialization.Serializable

@Serializable
data class PopularTracksResponse(
    val tracks: List<PopularTrackResponse>,
)
