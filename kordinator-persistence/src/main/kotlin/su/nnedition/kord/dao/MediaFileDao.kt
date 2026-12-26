package su.nnedition.kord.dao

import su.nnedition.kord.repository.media.MediaFileRepository

import su.nnedition.kord.domain.Genre
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.domain.RandomSearchCriteria
import java.time.Instant
import java.util.function.Consumer

/** Публичный фасад DAO для чтения и записи медиафайлов, состояния сканера и пользовательских запросов. */
class MediaFileDao(jdbcHelper: JdbcHelper) : AbstractDao(jdbcHelper), MediaFileRepository {
    private val reads = MediaFileDaoRead(jdbcHelper)
    private val albums = MediaFileDaoAlbumQueries(jdbcHelper)
    private val users = MediaFileDaoUserQueries(jdbcHelper)
    private val mutations = MediaFileDaoMutation(jdbcHelper)

    override fun getMediaFile(path: String, folderId: Int): MediaFile? = reads.getMediaFile(path, folderId)

    override fun getMediaFile(id: Int): MediaFile? = reads.getMediaFile(id)
    override fun getMediaFilesByRelativePath(path: String): List<MediaFile> = reads.getMediaFilesByRelativePath(path)
    override fun getChildrenOf(path: String, folderId: Int, onlyPresent: Boolean): List<MediaFile> = reads.getChildrenOf(path, folderId, onlyPresent)
    override fun getSongsForAlbum(artist: String, album: String): List<MediaFile> = reads.getSongsForAlbum(artist, album)
    override fun getVideos(count: Int, offset: Int, musicFolders: List<MusicFolder>): List<MediaFile> = reads.getVideos(count, offset, musicFolders)
    override fun getAudioFiles(count: Int, offset: Int, musicFolders: List<MusicFolder>): List<MediaFile> = reads.getAudioFiles(count, offset, musicFolders)
    override fun getArtistByName(name: String, musicFolders: List<MusicFolder>): MediaFile? = reads.getArtistByName(name, musicFolders)
    override fun getMusicFileInfo(path: String): MediaFile? = reads.getMusicFileInfo(path)
    override fun getMediaFileCount(folderId: Int?): Int = reads.getMediaFileCount(folderId)
    override fun getAudioTrackCount(folderId: Int): Int = reads.getAudioTrackCount(folderId)

    override fun createOrUpdateMediaFile(file: MediaFile, preInsertionCallback: Consumer<MediaFile>) =
        mutations.createOrUpdateMediaFile(file, preInsertionCallback)

    override fun deleteMediaFile(path: String, folderId: Int?) = mutations.deleteMediaFiles(listOf(path), folderId)
    override fun deleteMediaFiles(paths: Collection<String>, folderId: Int?) = mutations.deleteMediaFiles(paths, folderId)
    override fun deleteMediaFiles(folderId: Int?) = mutations.deleteMediaFiles(folderId)
    override fun getGenres(sortByAlbum: Boolean): List<Genre> = albums.getGenres(sortByAlbum)
    override fun updateGenres(genres: List<Genre>): Boolean = albums.updateGenres(genres)

    override fun getMostFrequentlyPlayedAlbums(offset: Int, count: Int, musicFolders: List<MusicFolder>) =
        albums.getMostFrequentlyPlayedAlbums(offset, count, musicFolders)
    override fun getMostRecentlyPlayedAlbums(offset: Int, count: Int, musicFolders: List<MusicFolder>) =
        albums.getMostRecentlyPlayedAlbums(offset, count, musicFolders)
    override fun getNewestAlbums(offset: Int, count: Int, musicFolders: List<MusicFolder>) = albums.getNewestAlbums(offset, count, musicFolders)
    override fun getAlphabeticalAlbums(offset: Int, count: Int, byArtist: Boolean, musicFolders: List<MusicFolder>) =
        albums.getAlphabeticalAlbums(offset, count, byArtist, musicFolders)
    override fun getAlbumsByYear(offset: Int, count: Int, fromYear: Int, toYear: Int, musicFolders: List<MusicFolder>) =
        albums.getAlbumsByYear(offset, count, fromYear, toYear, musicFolders)
    override fun getAlbumsByGenre(offset: Int, count: Int, genre: String, musicFolders: List<MusicFolder>) =
        albums.getAlbumsByGenre(offset, count, genre, musicFolders)
    override fun getSongsByGenre(genre: String, offset: Int, count: Int, musicFolders: List<MusicFolder>) =
        albums.getSongsByGenre(genre, offset, count, musicFolders)
    override fun getSongsByArtist(artist: String, offset: Int, count: Int, musicFolders: List<MusicFolder>) =
        albums.getSongsByArtist(artist, offset, count, musicFolders)
    override fun getSongByArtistAndTitle(artist: String?, title: String?, musicFolders: List<MusicFolder>) =
        albums.getSongByArtistAndTitle(artist, title, musicFolders)

    override fun getStarredAlbums(offset: Int, count: Int, username: String, musicFolders: List<MusicFolder>) =
        users.getStarredAlbums(offset, count, username, musicFolders)
    override fun getStarredDirectories(offset: Int, count: Int, username: String, musicFolders: List<MusicFolder>) =
        users.getStarredDirectories(offset, count, username, musicFolders)
    override fun getStarredFiles(offset: Int, count: Int, username: String, musicFolders: List<MusicFolder>) =
        users.getStarredFiles(offset, count, username, musicFolders)
    override fun getRandomSongs(criteria: RandomSearchCriteria, username: String) = users.getRandomSongs(criteria, username)
    override fun getAlbumCount(musicFolders: List<MusicFolder>) = users.getAlbumCount(musicFolders)
    override fun getPlayedAlbumCount(musicFolders: List<MusicFolder>) = users.getPlayedAlbumCount(musicFolders)
    override fun getStarredAlbumCount(username: String, musicFolders: List<MusicFolder>) = users.getStarredAlbumCount(username, musicFolders)
    override fun starMediaFiles(ids: List<Int>, username: String) = users.starMediaFiles(ids, username)
    override fun unstarMediaFiles(ids: List<Int>, username: String) = users.unstarMediaFiles(ids, username)
    override fun starMediaFile(id: Int, username: String) = users.starMediaFiles(listOf(id), username)
    override fun unstarMediaFile(id: Int, username: String) = users.unstarMediaFiles(listOf(id), username)
    override fun getMediaFileStarredDate(id: Int, username: String): Instant? = users.getMediaFileStarredDate(id, username)

    override fun markPresent(paths: Map<Int, Set<String>>, lastScanned: Instant) = mutations.markPresent(paths, lastScanned)
    override fun markNonPresent(lastScanned: Instant) = mutations.markNonPresent(lastScanned)
    override fun getArtistExpungeCandidates() = mutations.expungeCandidates(MediaFile.MediaType.DIRECTORY.name)
    override fun getAlbumExpungeCandidates() = mutations.expungeCandidates(MediaFile.MediaType.ALBUM.name)
    override fun getSongExpungeCandidates() = mutations.expungeSongCandidates()
    override fun expunge() = mutations.expunge()

    companion object {
        const val VERSION = MediaFileRepository.METADATA_VERSION
    }
}
