package su.nnedition.kord.service

import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.service.media.MediaFileService

data class VideoBookmark(
    val videoId: Int,
    val positionMillis: Long,
    val comment: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)

/** Stores per-account resume positions for videos in the core media catalog. */
class VideoBookmarkService(
    dataSource: DataSource,
    private val mediaFiles: MediaFileService,
) {
    private val bookmarks = MediaBookmarkStore(dataSource, BookmarkMediaType.VIDEO)

    fun list(userId: Long, accessibleLibraryIds: Set<Long>? = null): List<VideoBookmark> {
        return bookmarks.list(userId).mapNotNull { row ->
            val videoId = row.mediaId.toInt()
            if (accessibleVideo(videoId, accessibleLibraryIds) == null) null else {
                VideoBookmark(videoId, row.positionMillis, row.comment, row.createdAt, row.updatedAt)
            }
        }
    }

    fun set(
        userId: Long,
        videoId: Int,
        positionMillis: Long,
        comment: String?,
        accessibleLibraryIds: Set<Long>? = null,
    ): Boolean {
        require(videoId >= 0) { "Video ID must be non-negative" }
        require(positionMillis >= 0) { "Bookmark position must be non-negative" }
        require(comment == null || comment.length <= 1024) { "Bookmark comment must be at most 1024 characters" }
        val video = accessibleVideo(videoId, accessibleLibraryIds) ?: return false
        val durationMillis = ((video.duration ?: 0.0) * 1000.0).toLong()
        if (durationMillis > 0 && durationMillis - positionMillis < END_BOOKMARK_WINDOW_MS) {
            delete(userId, videoId)
            return true
        }

        bookmarks.save(userId, videoId.toLong(), positionMillis, comment)
        return true
    }

    fun delete(userId: Long, videoId: Int, accessibleLibraryIds: Set<Long>? = null): Boolean {
        if (accessibleVideo(videoId, accessibleLibraryIds) == null) return false
        return delete(userId, videoId)
    }

    private fun delete(userId: Long, videoId: Int): Boolean = bookmarks.delete(userId, videoId.toLong())

    private fun accessibleVideo(videoId: Int, accessibleLibraryIds: Set<Long>?): MediaFile? {
        if (videoId < 0) return null
        val video = mediaFiles.getMediaFile(videoId) ?: return null
        if (!video.isVideo || !video.isPresent) return null
        if (accessibleLibraryIds != null && video.folderId!!.toLong() !in accessibleLibraryIds) return null
        return video
    }

    private companion object {
        const val END_BOOKMARK_WINDOW_MS = 60_000L
    }
}
