package su.nnedition.kord.dao

import su.nnedition.kord.repository.media.AlbumRepository

import su.nnedition.kord.domain.Album
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import java.time.Instant

/** Публичный фасад DAO альбомов с разделением ответственности за чтение и изменение данных. */
class AlbumDao(jdbcHelper: JdbcHelper) : AbstractDao(jdbcHelper), AlbumRepository {
    private val reads = AlbumDaoRead(jdbcHelper)
    private val mutations = AlbumDaoMutation(jdbcHelper)

    override fun getAlbum(id: Int): Album? = reads.getAlbum(id)
    override fun getAlbum(artistName: String, albumName: String): Album? = reads.getAlbum(artistName, albumName)
    override fun getAlbumForFile(file: MediaFile): Album? = reads.getAlbumForFile(file)
    override fun getAlbumsForArtist(artist: String, musicFolders: List<MusicFolder>) = reads.getAlbumsForArtist(artist, musicFolders)
    override fun createOrUpdateAlbum(album: Album) = mutations.createOrUpdateAlbum(album)
    override fun getAlphabeticalAlbums(offset: Int, count: Int, byArtist: Boolean, ignoreCase: Boolean, musicFolders: List<MusicFolder>) =
        reads.getAlphabeticalAlbums(offset, count, byArtist, ignoreCase, musicFolders)
    override fun getAlbumCount(musicFolders: List<MusicFolder>) = reads.getAlbumCount(musicFolders)
    override fun getMostFrequentlyPlayedAlbums(offset: Int, count: Int, musicFolders: List<MusicFolder>) =
        reads.getMostFrequentlyPlayedAlbums(offset, count, musicFolders)
    override fun getMostRecentlyPlayedAlbums(offset: Int, count: Int, musicFolders: List<MusicFolder>) =
        reads.getMostRecentlyPlayedAlbums(offset, count, musicFolders)
    override fun getNewestAlbums(offset: Int, count: Int, musicFolders: List<MusicFolder>) = reads.getNewestAlbums(offset, count, musicFolders)
    override fun getStarredAlbums(offset: Int, count: Int, username: String, musicFolders: List<MusicFolder>) =
        reads.getStarredAlbums(offset, count, username, musicFolders)
    override fun getAlbumsByGenre(offset: Int, count: Int, genre: String, musicFolders: List<MusicFolder>) =
        reads.getAlbumsByGenre(offset, count, genre, musicFolders)
    override fun getAlbumsByYear(offset: Int, count: Int, fromYear: Int, toYear: Int, musicFolders: List<MusicFolder>) =
        reads.getAlbumsByYear(offset, count, fromYear, toYear, musicFolders)
    override fun markNonPresent(lastScanned: Instant) = mutations.markNonPresent(lastScanned)
    override fun getExpungeCandidates() = mutations.getExpungeCandidates()
    override fun expunge() = mutations.expunge()
    override fun starAlbum(albumId: Int, username: String) = mutations.starAlbum(albumId, username)
    override fun unstarAlbum(albumId: Int, username: String) = mutations.unstarAlbum(albumId, username)
    override fun getAlbumStarredDate(albumId: Int, username: String): Instant? = mutations.getAlbumStarredDate(albumId, username)
}
