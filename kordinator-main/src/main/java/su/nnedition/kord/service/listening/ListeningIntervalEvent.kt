package su.nnedition.kord.service.listening

import java.util.UUID

data class ListeningIntervalEvent(
    val eventId: UUID,
    val sessionId: UUID,
    val trackId: Long,
    val startMs: Long,
    val endMs: Long,
)
