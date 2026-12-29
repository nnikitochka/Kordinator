package su.nnedition.kord.service.playback

data class PlaybackSnapshot(
    val state: PlaybackState,
    val sessionId: String? = null,
    val trackId: Long? = null,
    val positionMs: Long? = null,
)
