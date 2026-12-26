package su.nnedition.kord.api.module.track.lyric

import kotlinx.serialization.Serializable

@Serializable
data class TrackLyricsResponse(val offsetMillis: Long, val lines: List<TrackLyricLineResponse>)
