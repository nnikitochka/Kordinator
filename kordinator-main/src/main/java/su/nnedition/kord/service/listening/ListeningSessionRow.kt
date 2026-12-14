package su.nnedition.kord.service.listening

import java.time.Instant
import java.util.UUID

data class ListeningSessionRow(
    val sessionId: UUID,
    val trackId: Long,
    val startedAt: Instant,
    val verifiedDurationSeconds: Int?,
    val completedListens: Long,
)
