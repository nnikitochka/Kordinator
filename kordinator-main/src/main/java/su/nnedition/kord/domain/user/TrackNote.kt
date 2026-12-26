package su.nnedition.kord.domain.user

import java.time.Instant

data class TrackNote(
    val trackId: Long,
    val note: String,
    val createdAt: Instant,
    val updatedAt: Instant,
)
