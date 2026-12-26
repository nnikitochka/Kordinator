package su.nnedition.kord.api.module.search

import kotlinx.serialization.Serializable

import su.nnedition.kord.api.module.track.TrackResponse

@Serializable
data class SearchResponse(
    val query: String,
    val offset: Int,
    val totalHits: Long,
    val tracks: List<TrackResponse>,
)
