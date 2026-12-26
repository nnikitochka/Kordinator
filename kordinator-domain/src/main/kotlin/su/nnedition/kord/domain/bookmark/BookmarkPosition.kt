package su.nnedition.kord.domain.bookmark

import java.time.Instant

/** Позиция и история обновления пользовательской закладки. */
data class BookmarkPosition(
    val mediaId: Long,
    val positionMillis: Long,
    val comment: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)
