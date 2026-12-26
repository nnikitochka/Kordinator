package su.nnedition.kord.repository.media

import su.nnedition.kord.domain.Genre
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.domain.RandomSearchCriteria
import java.time.Instant
import java.util.function.Consumer

/** Доступ к сохранённым метаданным медиафайлов, состоянию обхода и историческим запросам каталога. */
interface MediaFileRepository {
    fun getMediaFile(path: String, folderId: Int): MediaFile?
    fun getMediaFile(id: Int): MediaFile?
    fun getMediaFilesByRelativePath(path: String): List<MediaFile>
    fun getChildrenOf(path: String, folderId: Int, onlyPresent: Boolean): List<MediaFile>
    fun getSongsForAlbum(artist: String, album: String): List<MediaFile>
    fun getVideos(count: Int, offset: Int, musicFolders: List<MusicFolder>): List<MediaFile>
    fun getAudioFiles(count: Int, offset: Int, musicFolders: List<MusicFolder>): List<MediaFile>
    fun getArtistByName(name: String, musicFolders: List<MusicFolder>): MediaFile?
    fun getMusicFileInfo(path: String): MediaFile?
    fun getMediaFileCount(folderId: Int?): Int
    fun getAudioTrackCount(folderId: Int): Int
    fun createOrUpdateMediaFile(file: MediaFile, preInsertionCallback: Consumer<MediaFile>)
    fun deleteMediaFile(path: String, folderId: Int?)
    fun deleteMediaFiles(paths: Collection<String>, folderId: Int?)
    fun deleteMediaFiles(folderId: Int?)
    fun getGenres(sortByAlbum: Boolean): List<Genre>
    fun updateGenres(genres: List<Genre>): Boolean

    fun getMostFrequentlyPlayedAlbums(offset: Int, count: Int, musicFolders: List<MusicFolder>): List<MediaFile>
    fun getMostRecentlyPlayedAlbums(offset: Int, count: Int, musicFolders: List<MusicFolder>): List<MediaFile>
    fun getNewestAlbums(offset: Int, count: Int, musicFolders: List<MusicFolder>): List<MediaFile>
    fun getAlphabeticalAlbums(offset: Int, count: Int, byArtist: Boolean, musicFolders: List<MusicFolder>): List<MediaFile>
    fun getAlbumsByYear(offset: Int, count: Int, fromYear: Int, toYear: Int, musicFolders: List<MusicFolder>): List<MediaFile>
    fun getAlbumsByGenre(offset: Int, count: Int, genre: String, musicFolders: List<MusicFolder>): List<MediaFile>
    fun getSongsByGenre(genre: String, offset: Int, count: Int, musicFolders: List<MusicFolder>): List<MediaFile>
    fun getSongsByArtist(artist: String, offset: Int, count: Int, musicFolders: List<MusicFolder>): List<MediaFile>
    fun getSongByArtistAndTitle(artist: String?, title: String?, musicFolders: List<MusicFolder>): MediaFile?

    fun getStarredAlbums(offset: Int, count: Int, username: String, musicFolders: List<MusicFolder>): List<MediaFile>
    fun getStarredDirectories(offset: Int, count: Int, username: String, musicFolders: List<MusicFolder>): List<MediaFile>
    fun getStarredFiles(offset: Int, count: Int, username: String, musicFolders: List<MusicFolder>): List<MediaFile>
    fun getRandomSongs(criteria: RandomSearchCriteria, username: String): List<MediaFile>
    fun getAlbumCount(musicFolders: List<MusicFolder>): Int
    fun getPlayedAlbumCount(musicFolders: List<MusicFolder>): Int
    fun getStarredAlbumCount(username: String, musicFolders: List<MusicFolder>): Int
    fun starMediaFiles(ids: List<Int>, username: String)
    fun unstarMediaFiles(ids: List<Int>, username: String)
    fun starMediaFile(id: Int, username: String)
    fun unstarMediaFile(id: Int, username: String)
    fun getMediaFileStarredDate(id: Int, username: String): Instant?

    fun markPresent(paths: Map<Int, Set<String>>, lastScanned: Instant): Boolean
    fun markNonPresent(lastScanned: Instant)
    fun getArtistExpungeCandidates(): List<Int>
    fun getAlbumExpungeCandidates(): List<Int>
    fun getSongExpungeCandidates(): List<Int>
    fun expunge()

    companion object {
        /** Версия сохранённых метаданных, необходимая для их повторного чтения. */
        const val METADATA_VERSION = 6
    }
}
