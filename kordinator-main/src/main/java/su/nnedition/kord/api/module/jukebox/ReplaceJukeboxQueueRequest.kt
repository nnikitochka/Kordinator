package su.nnedition.kord.api.module.jukebox

import kotlinx.serialization.Serializable

@Serializable
data class ReplaceJukeboxQueueRequest(
    val trackIds: List<Long> = emptyList()
)
