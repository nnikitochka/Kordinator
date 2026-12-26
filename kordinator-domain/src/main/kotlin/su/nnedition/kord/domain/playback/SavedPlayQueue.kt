package su.nnedition.kord.domain.playback

import java.time.Instant

data class SavedPlayQueue(
    val trackIds: List<Long>,
    val currentTrackId: Long?,
    val positionMillis: Long,
    val updatedAt: Instant?,
)
