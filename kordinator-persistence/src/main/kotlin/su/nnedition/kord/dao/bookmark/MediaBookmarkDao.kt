package su.nnedition.kord.dao.bookmark

import javax.sql.DataSource
import su.nnedition.kord.domain.bookmark.BookmarkKind
import su.nnedition.kord.domain.bookmark.BookmarkPosition
import su.nnedition.kord.repository.bookmark.MediaBookmarkRepository

/** Общий слой хранения JDBC для пользовательских позиций возобновления воспроизведения. */
class MediaBookmarkDao(dataSource: DataSource) : MediaBookmarkRepository {
    private val tracks = MediaBookmarkStore(dataSource, BookmarkMediaType.TRACK)
    private val videos = MediaBookmarkStore(dataSource, BookmarkMediaType.VIDEO)

    override fun list(userId: Long, kind: BookmarkKind): List<BookmarkPosition> = store(kind).list(userId)

    override fun save(userId: Long, kind: BookmarkKind, mediaId: Long, positionMillis: Long, comment: String?) =
        store(kind).save(userId, mediaId, positionMillis, comment)

    override fun delete(userId: Long, kind: BookmarkKind, mediaId: Long): Boolean = store(kind).delete(userId, mediaId)

    private fun store(kind: BookmarkKind): MediaBookmarkStore = when (kind) {
        BookmarkKind.TRACK -> tracks
        BookmarkKind.VIDEO -> videos
    }
}
