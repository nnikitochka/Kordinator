package su.nnedition.kord.api.module.share

import kotlinx.serialization.Serializable

import su.nnedition.kord.api.module.track.TrackResponse

@Serializable
data class ShareResponse(
    val id: Long,
    val trackIds: List<Long>,
    val description: String?,
    val createdAt: String,
    val expiresAt: String?,
    val visitCount: Long,
    val lastVisitedAt: String?,
    val token: String?,
    val tracks: List<TrackResponse>,
)
