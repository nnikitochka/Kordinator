package su.nnedition.kord.api.module.listening

import kotlinx.serialization.Serializable

@Serializable
data class RecordListeningIntervalsRequest(
    val events: List<ListeningIntervalRequest>,
)
