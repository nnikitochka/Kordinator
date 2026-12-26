package su.nnedition.kord.service.library

import su.nnedition.kord.repository.media.MediaFileRepository
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.service.media.MediaFolderService

class LibraryCatalogService(
    private val files: MediaFileRepository,
    private val folders: MediaFolderService,
) {
    fun audioTrackCount(folderId: Int): Int = files.getAudioTrackCount(folderId)

    fun videos(scope: Set<Long>?, limit: Int, offset: Int): VideoSlice {
        val visible = folders.accessibleFolders(scope)
        val rows = files.getVideos(limit + 1, offset, visible)
        return VideoSlice(rows.take(limit), rows.size > limit)
    }

    data class VideoSlice(val items: List<MediaFile>, val hasMore: Boolean)
}
