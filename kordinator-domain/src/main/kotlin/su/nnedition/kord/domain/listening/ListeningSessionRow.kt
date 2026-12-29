package su.nnedition.kord.domain.listening

import java.time.Instant
import java.util.UUID

data class ListeningSessionRow(
    val sessionId: UUID,
    val trackId: Long,
    val startedAt: Instant,
    val verifiedDurationSeconds: Int?,
    val completedListens: Long,
    val playerId: String? = null,
)
