package su.nnedition.kord.api.module.video.playback

import kotlinx.serialization.Serializable

@Serializable
data class VideoPlaybackSessionResponse(
    val id: String,
    val videoId: Int,
    val playlistUrl: String,
    val expiresAt: String,
)
