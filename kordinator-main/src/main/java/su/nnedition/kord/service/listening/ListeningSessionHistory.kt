package su.nnedition.kord.service.listening

import java.time.Instant
import java.util.UUID

data class ListeningSessionHistory(
    val sessionId: UUID,
    val trackId: Long,
    val startedAt: Instant,
    val verifiedDurationSeconds: Int?,
    val completedListens: Long,
    val uniqueCoveredMs: Long,
    val totalCoveredMs: Long,
    val intervals: List<ListeningIntervalHistory>,
)
