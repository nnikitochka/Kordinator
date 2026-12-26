package su.nnedition.kord.api.module.share

import kotlinx.serialization.Serializable

import su.nnedition.kord.api.module.track.TrackResponse

@Serializable
data class PublicShareTrackResponse(
    val track: TrackResponse,
    val streamUrl: String,
)
