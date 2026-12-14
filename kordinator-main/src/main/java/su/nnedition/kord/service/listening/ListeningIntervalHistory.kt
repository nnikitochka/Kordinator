package su.nnedition.kord.service.listening

import java.time.Instant
import java.util.UUID

data class ListeningIntervalHistory(
    val eventId: UUID,
    val startMs: Long,
    val endMs: Long,
    val recordedAt: Instant,
)
