package su.nnedition.kord.api.module.track.lyric

import kotlinx.serialization.Serializable

@Serializable
data class TrackLyricLineResponse(val startMs: Long, val text: String)
