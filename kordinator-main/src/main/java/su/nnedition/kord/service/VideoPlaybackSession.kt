package su.nnedition.kord.service

import kotlinx.serialization.Serializable

@Serializable
data class VideoPlaybackSession(
    val id: String,
    val videoId: Int,
    val playlistUrl: String,
    val expiresAt: String,
)
