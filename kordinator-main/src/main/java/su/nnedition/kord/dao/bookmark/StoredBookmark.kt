package su.nnedition.kord.dao.bookmark

import java.time.Instant

internal data class StoredBookmark(
    val mediaId: Long,
    val positionMillis: Long,
    val comment: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)
