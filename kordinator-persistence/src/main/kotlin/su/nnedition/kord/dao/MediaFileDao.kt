package su.nnedition.kord.dao

import su.nnedition.kord.repository.media.MediaFileRepository

import su.nnedition.kord.domain.Genre
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import java.time.Instant
import java.util.function.Consumer

/** Публичный фасад DAO для чтения и записи медиафайлов, состояния сканера и запросов каталога. */
class MediaFileDao(jdbcHelper: JdbcHelper) : AbstractDao(jdbcHelper), MediaFileRepository {
    private val reads = MediaFileDaoRead(jdbcHelper)
    private val albums = MediaFileDaoAlbumQueries(jdbcHelper)
    private val mutations = MediaFileDaoMutation(jdbcHelper)

    override fun getMediaFile(path: String, folderId: Int): MediaFile? = reads.getMediaFile(path, folderId)

    override fun getMediaFile(id: Int): MediaFile? = reads.getMediaFile(id)
    override fun getMediaFilesByRelativePath(path: String): List<MediaFile> = reads.getMediaFilesByRelativePath(path)
    override fun getChildrenOf(path: String, folderId: Int, onlyPresent: Boolean): List<MediaFile> = reads.getChildrenOf(path, folderId, onlyPresent)
    override fun getSongsForAlbum(albumId: Int): List<MediaFile> = reads.getSongsForAlbum(albumId)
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

    override fun getAlbumCount(musicFolders: List<MusicFolder>) = albums.getAlbumCount(musicFolders)
    override fun getPlayedAlbumCount(musicFolders: List<MusicFolder>) = albums.getPlayedAlbumCount(musicFolders)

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
