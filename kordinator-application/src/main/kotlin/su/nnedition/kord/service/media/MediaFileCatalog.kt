package su.nnedition.kord.service.media

import su.nnedition.kord.domain.Album
import su.nnedition.kord.domain.MediaFile
import java.time.Instant

/** Запросы альбомов, жанров, истории воспроизведения и рекомендаций для медиафайлов. */
internal class MediaFileCatalog(
    private val service: MediaFileService
) {
    fun getRandomSongsForParent(parent: MediaFile, count: Int): List<MediaFile> {
        val children = service.children.getDescendantsOf(parent, false)
        removeVideoFiles(children)
        if (children.isEmpty()) return children
        children.shuffle()
        return children.subList(0, minOf(count, children.size))
    }

    fun removeVideoFiles(files: List<MediaFile>) {
        (files as MutableList<MediaFile>).removeIf(MediaFile::isVideo)
    }

    fun incrementPlayCount(file: MediaFile) {
        val now = Instant.now()
        file.lastPlayed = now
        file.playCount += 1
        service.updateMediaFile(file)

        val parent = service.getParentOf(file)
        if (!service.isRoot(parent!!)) {
            parent.lastPlayed = now
            parent.playCount += 1
            service.updateMediaFile(parent)
        }

        val album: Album? = service.albumDao.getAlbumForFile(file)
        if (album != null) {
            album.lastPlayed = now
            album.incrementPlayCount()
            service.albumDao.createOrUpdateAlbum(album)
        }
    }
}
