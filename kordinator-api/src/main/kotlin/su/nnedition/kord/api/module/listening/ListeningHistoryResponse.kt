package su.nnedition.kord.api.module.listening

import kotlinx.serialization.Serializable

@Serializable
data class ListeningHistoryResponse(
    val sessions: List<ListeningSessionResponse>,
)
