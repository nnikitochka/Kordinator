package su.nnedition.kord.service

import su.nnedition.kord.domain.bookmark.BookmarkKind
import su.nnedition.kord.repository.bookmark.MediaBookmarkRepository

/** Хранит позиции возобновления воспроизведения треков для аккаунтов Kordinator. */
class TrackBookmarkService(
    dao: MediaBookmarkRepository,
    private val mediaCatalog: MediaCatalogService,
) {
    private val bookmarks = dao

    fun list(userId: Long, accessibleLibraryIds: Set<Long>? = null): List<TrackBookmark> {
        return bookmarks.list(userId, BookmarkKind.TRACK).mapNotNull { row ->
            mediaCatalog.track(row.mediaId, accessibleLibraryIds)?.let {
                TrackBookmark(it, row.positionMillis, row.comment, row.createdAt, row.updatedAt)
            }
        }
    }

    fun set(
        userId: Long,
        trackId: Long,
        positionMillis: Long,
        comment: String?,
        accessibleLibraryIds: Set<Long>? = null,
    ): Boolean {
        BookmarkProgressPolicy.validate(positionMillis, comment)
        val track = mediaCatalog.track(trackId, accessibleLibraryIds) ?: return false
        val durationMillis = track.durationSeconds.toLong() * 1000L
        if (BookmarkProgressPolicy.shouldDeleteAtEnd(durationMillis, positionMillis)) {
            delete(userId, trackId)
            return true
        }
        bookmarks.save(userId, BookmarkKind.TRACK, trackId, positionMillis, comment)
        return true
    }

    fun delete(userId: Long, trackId: Long): Boolean = bookmarks.delete(userId, BookmarkKind.TRACK, trackId)
}
