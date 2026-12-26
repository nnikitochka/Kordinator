package su.nnedition.kord.api.module.user.playback

import kotlinx.serialization.Serializable

@Serializable
data class PlayQueueTrackResponse(val id: Long, val title: String, val artist: String?, val album: String?, val durationSeconds: Int)
