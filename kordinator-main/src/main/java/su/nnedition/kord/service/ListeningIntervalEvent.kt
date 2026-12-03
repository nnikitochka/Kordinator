package su.nnedition.kord.service

import java.util.UUID

data class ListeningIntervalEvent(
    val eventId: UUID,
    val sessionId: UUID,
    val trackId: Long,
    val startMs: Long,
    val endMs: Long,
)
