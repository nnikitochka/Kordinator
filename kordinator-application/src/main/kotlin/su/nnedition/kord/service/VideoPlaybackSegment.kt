package su.nnedition.kord.service

import java.io.InputStream

data class VideoPlaybackSegment(
    val stream: InputStream,
    val contentLength: Long,
)
