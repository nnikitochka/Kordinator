package su.nnedition.kord.api.module.listening

import kotlinx.serialization.Serializable

@Serializable
data class ListeningIntervalResponse(
    val eventId: String,
    val startMs: Long,
    val endMs: Long,
    val recordedAt: String,
)
