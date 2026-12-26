package su.nnedition.kord.service

import java.time.Instant

data class VideoBookmark(
    val videoId: Int,
    val positionMillis: Long,
    val comment: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)
