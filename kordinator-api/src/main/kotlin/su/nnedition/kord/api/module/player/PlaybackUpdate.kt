package su.nnedition.kord.api.module.player

import kotlinx.serialization.Serializable

@Serializable
data class PlaybackUpdate(
    val state: String, val sessionId: String? = null, val trackId: Long? = null, val positionMs: Long? = null,
)
