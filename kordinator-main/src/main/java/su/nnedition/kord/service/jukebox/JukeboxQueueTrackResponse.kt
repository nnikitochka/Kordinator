package su.nnedition.kord.service.jukebox

import kotlinx.serialization.Serializable

@Serializable
data class JukeboxQueueTrackResponse(
    val trackId: Long,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationSeconds: Int?,
)