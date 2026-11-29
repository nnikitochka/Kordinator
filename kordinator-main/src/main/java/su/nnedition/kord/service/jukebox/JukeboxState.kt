package su.nnedition.kord.service.jukebox

import kotlinx.serialization.Serializable

@Serializable
data class JukeboxState(
    val status: String,
    val currentIndex: Int,
    val positionSeconds: Int,
    val gain: Float,
    val tracks: List<JukeboxQueueTrackResponse>,
)