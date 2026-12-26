package su.nnedition.kord.api.module.user.playback

import kotlinx.serialization.Serializable

@Serializable
data class PlayQueueResponse(
    val trackIds: List<Long>,
    val currentTrackId: Long?,
    val positionMillis: Long,
    val updatedAt: String?,
    val tracks: List<PlayQueueTrackResponse>,
)
