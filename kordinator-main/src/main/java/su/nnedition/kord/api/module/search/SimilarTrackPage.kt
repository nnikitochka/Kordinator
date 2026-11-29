package su.nnedition.kord.api.module.search

import kotlinx.serialization.Serializable

import su.nnedition.kord.api.module.track.TrackResponse

@Serializable
data class SimilarTrackPage(
    val artist: String?,
    val items: List<TrackResponse>,
    val count: Int,
)
