package su.nnedition.kord.repository.media

import su.nnedition.kord.domain.Artist
import su.nnedition.kord.domain.MusicFolder
import java.time.Instant

/** Доступ к сохранённым исполнителям и их состоянию сканирования. */
interface ArtistRepository {
    fun getArtist(artistName: String, folderId: Int): Artist?
    fun getArtist(artistName: String, musicFolders: List<MusicFolder>): Artist?
    fun getArtist(id: Int): Artist?
    fun createOrUpdateArtist(artist: Artist)
    fun getAlphabetialArtists(offset: Int, count: Int, musicFolders: List<MusicFolder>): List<Artist>
    fun getStarredArtists(offset: Int, count: Int, username: String, musicFolders: List<MusicFolder>): List<Artist>
    fun markPresent(artistId: Int, lastScanned: Instant)
    fun markNonPresent(lastScanned: Instant)
    fun getExpungeCandidates(): List<Int>
    fun expunge()
    fun starArtist(artistId: Int, username: String)
    fun unstarArtist(artistId: Int, username: String)
    fun getArtistStarredDate(artistId: Int, username: String): Instant?
}
