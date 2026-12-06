package su.nnedition.kord.service

import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.service.library.scan.CatalogTrack

data class TrackBookmark(
    val track: CatalogTrack,
    val positionMillis: Long,
    val comment: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)

/** Stores track resume positions for Kordinator accounts. */
class TrackBookmarkService(
    dataSource: DataSource,
    private val mediaCatalog: KtorCoreMediaCatalogService,
) {
    private val bookmarks = MediaBookmarkStore(dataSource, BookmarkMediaType.TRACK)

    fun list(userId: Long, accessibleLibraryIds: Set<Long>? = null): List<TrackBookmark> {
        return bookmarks.list(userId).mapNotNull { row ->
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
        bookmarks.save(userId, trackId, positionMillis, comment)
        return true
    }

    fun delete(userId: Long, trackId: Long): Boolean = bookmarks.delete(userId, trackId)
}
