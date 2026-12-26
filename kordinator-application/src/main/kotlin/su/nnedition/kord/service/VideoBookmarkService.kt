package su.nnedition.kord.service

import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.bookmark.BookmarkKind
import su.nnedition.kord.repository.bookmark.MediaBookmarkRepository
import su.nnedition.kord.service.media.MediaFileService

/** Хранит позиции возобновления воспроизведения видео для каждого аккаунта в основном медиакаталоге. */
class VideoBookmarkService(
    dao: MediaBookmarkRepository,
    private val mediaFiles: MediaFileService,
) {
    private val bookmarks = dao

    fun list(userId: Long, accessibleLibraryIds: Set<Long>? = null): List<VideoBookmark> {
        return bookmarks.list(userId, BookmarkKind.VIDEO).mapNotNull { row ->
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
        BookmarkProgressPolicy.validate(positionMillis, comment)
        val video = accessibleVideo(videoId, accessibleLibraryIds) ?: return false
        val durationMillis = ((video.duration ?: 0.0) * 1000.0).toLong()
        if (BookmarkProgressPolicy.shouldDeleteAtEnd(durationMillis, positionMillis)) {
            delete(userId, videoId)
            return true
        }

        bookmarks.save(userId, BookmarkKind.VIDEO, videoId.toLong(), positionMillis, comment)
        return true
    }

    fun delete(userId: Long, videoId: Int, accessibleLibraryIds: Set<Long>? = null): Boolean {
        if (accessibleVideo(videoId, accessibleLibraryIds) == null) return false
        return delete(userId, videoId)
    }

    private fun delete(userId: Long, videoId: Int): Boolean = bookmarks.delete(userId, BookmarkKind.VIDEO, videoId.toLong())

    private fun accessibleVideo(videoId: Int, accessibleLibraryIds: Set<Long>?): MediaFile? {
        if (videoId < 0) return null
        val video = mediaFiles.getMediaFile(videoId) ?: return null
        if (!video.isVideo || !video.isPresent) return null
        if (accessibleLibraryIds != null && video.folderId!!.toLong() !in accessibleLibraryIds) return null
        return video
    }
}
