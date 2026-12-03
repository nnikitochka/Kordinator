package su.nnedition.kord.api.module.listening

import kotlinx.serialization.Serializable

@Serializable
data class AcceptedListeningEventsResponse(
    val acceptedEventIds: List<String>,
)
