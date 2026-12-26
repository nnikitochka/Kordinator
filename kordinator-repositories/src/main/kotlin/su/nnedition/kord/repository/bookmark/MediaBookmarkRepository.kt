package su.nnedition.kord.repository.bookmark

import su.nnedition.kord.domain.bookmark.BookmarkKind
import su.nnedition.kord.domain.bookmark.BookmarkPosition

/** Доступ к позициям возобновления воспроизведения треков и видео конкретной учётной записи. */
interface MediaBookmarkRepository {
    fun list(userId: Long, kind: BookmarkKind): List<BookmarkPosition>
    fun save(userId: Long, kind: BookmarkKind, mediaId: Long, positionMillis: Long, comment: String?)
    fun delete(userId: Long, kind: BookmarkKind, mediaId: Long): Boolean
}
