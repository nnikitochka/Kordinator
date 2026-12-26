package su.nnedition.kord.repository.media

import su.nnedition.kord.domain.Album
import su.nnedition.kord.domain.AlbumKey
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import java.time.Instant

/** Доступ к сохранённым альбомам каталога и их состоянию сканирования. */
interface AlbumRepository {
    fun getAlbum(id: Int): Album?
    fun getAlbum(key: AlbumKey): Album?
    fun getAlbumForFile(file: MediaFile): Album?
    fun getAlbumsForArtist(artist: String, musicFolders: List<MusicFolder>): List<Album>
    fun createOrUpdateAlbum(album: Album)
    fun getAlphabeticalAlbums(offset: Int, count: Int, byArtist: Boolean, ignoreCase: Boolean, musicFolders: List<MusicFolder>): List<Album>
    fun getAlbumCount(musicFolders: List<MusicFolder>): Int
    fun getMostFrequentlyPlayedAlbums(offset: Int, count: Int, musicFolders: List<MusicFolder>): List<Album>
    fun getMostRecentlyPlayedAlbums(offset: Int, count: Int, musicFolders: List<MusicFolder>): List<Album>
    fun getNewestAlbums(offset: Int, count: Int, musicFolders: List<MusicFolder>): List<Album>
    fun getStarredAlbums(offset: Int, count: Int, username: String, musicFolders: List<MusicFolder>): List<Album>
    fun getAlbumsByGenre(offset: Int, count: Int, genre: String, musicFolders: List<MusicFolder>): List<Album>
    fun getAlbumsByYear(offset: Int, count: Int, fromYear: Int, toYear: Int, musicFolders: List<MusicFolder>): List<Album>
    fun markNonPresent(lastScanned: Instant)
    fun getExpungeCandidates(): List<Int>
    fun expunge()
    fun starAlbum(albumId: Int, username: String)
    fun unstarAlbum(albumId: Int, username: String)
    fun getAlbumStarredDate(albumId: Int, username: String): Instant?
}
