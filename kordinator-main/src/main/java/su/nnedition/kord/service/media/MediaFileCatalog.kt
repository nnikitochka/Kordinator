package su.nnedition.kord.service.media

import su.nnedition.kord.domain.Album
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.RandomSearchCriteria
import java.time.Instant
import java.util.Collections

/** Album, genre, play-history and recommendation queries for media files. */
internal class MediaFileCatalog(
    private val service: MediaFileService
) {
    fun getRandomSongsForParent(parent: MediaFile, count: Int): List<MediaFile> {
        val children = service.children.getDescendantsOf(parent, false)
        removeVideoFiles(children)
        if (children.isEmpty()) return children
        Collections.shuffle(children as MutableList<MediaFile>)
        return children.subList(0, minOf(count, children.size))
    }

    fun getRandomSongs(criteria: RandomSearchCriteria, username: String): List<MediaFile> =
        service.mediaFileDao.getRandomSongs(criteria, username)

    fun removeVideoFiles(files: List<MediaFile>) {
        (files as MutableList<MediaFile>).removeIf(MediaFile::isVideo)
    }

    fun getMediaFileStarredDate(id: Int, username: String): Instant? =
        service.mediaFileDao.getMediaFileStarredDate(id, username)

    fun populateStarredDate(mediaFiles: List<MediaFile>, username: String) {
        mediaFiles.forEach { populateStarredDate(it, username) }
    }

    fun populateStarredDate(mediaFile: MediaFile, username: String) {
        mediaFile.starredDate = service.mediaFileDao.getMediaFileStarredDate(mediaFile.id!!, username)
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

        val album: Album? = service.albumDao.getAlbum(file.albumArtist!!, file.albumName!!)
        if (album != null) {
            album.lastPlayed = now
            album.incrementPlayCount()
            service.albumDao.createOrUpdateAlbum(album)
        }
    }
}
