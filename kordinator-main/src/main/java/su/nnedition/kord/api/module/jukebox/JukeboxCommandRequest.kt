package su.nnedition.kord.api.module.jukebox

import kotlinx.serialization.Serializable

@Serializable
data class JukeboxCommandRequest(
    val action: String,
    val index: Int? = null,
    val offsetSeconds: Int? = null,
    val gain: Float? = null,
)
