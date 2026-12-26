package su.nnedition.kord.api.module.track

import kotlinx.serialization.Serializable

@Serializable
data class TrackSummaryResponse(
    val id: Long,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationSeconds: Int,
    val artists: List<String>,
    val artistIds: List<String>,
    val albumId: String?,
    val albumArtistId: String?,
)
