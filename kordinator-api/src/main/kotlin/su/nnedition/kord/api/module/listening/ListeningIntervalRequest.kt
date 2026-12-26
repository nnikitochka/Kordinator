package su.nnedition.kord.api.module.listening

import kotlinx.serialization.Serializable

@Serializable
data class ListeningIntervalRequest(
    val eventId: String,
    val sessionId: String,
    val trackId: Long,
    val startMs: Long,
    val endMs: Long,
)
