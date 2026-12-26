package su.nnedition.kord.api.module.listening

import kotlinx.serialization.Serializable

@Serializable
data class OpenListeningSessionRequest(
    val sessionId: String,
    val trackId: Long,
)
