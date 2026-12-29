package su.nnedition.kord.api.module.listening

import kotlinx.serialization.Serializable

@Serializable
data class ListeningSessionResponse(
    val sessionId: String,
    val trackId: Long,
    val startedAt: String,
    val verifiedDurationMs: Long?,
    val completedListens: Long,
    val uniqueCoveredMs: Long,
    val totalCoveredMs: Long,
    val intervals: List<ListeningIntervalResponse>,
    val playerId: String? = null,
)
