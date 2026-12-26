package su.nnedition.kord.service.lastfm

import su.nnedition.kord.repository.media.ArtistRepository
import su.nnedition.kord.repository.media.MediaFileRepository
import su.nnedition.kord.domain.Album
import su.nnedition.kord.domain.AlbumNotes
import su.nnedition.kord.domain.Artist
import su.nnedition.kord.domain.ArtistBio
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.service.media.MediaFileService
import java.nio.file.Path
import java.util.Locale

/** Предоставляет рекомендации и метаданные исполнителей и альбомов через Last.fm. */
class LastFmService(
    mediaFileDao: MediaFileRepository,
    mediaFileService: MediaFileService,
    artistDao: ArtistRepository
) {
    private var mediaFiles = mediaFileDao
    private var mediaFileService = mediaFileService
    private var artists = artistDao

    fun init(home: Path) {
        LastFmClientConfiguration.initialize(home)
    }

    fun getSimilarArtists(
        mediaFile: MediaFile?,
        count: Int,
        includeNotPresent: Boolean,
        musicFolders: List<MusicFolder>
    ): List<MediaFile> = recommendations().getSimilarArtists(mediaFile, count, includeNotPresent, musicFolders)

    fun getSimilarArtists(
        artist: Artist?,
        count: Int,
        includeNotPresent: Boolean,
        musicFolders: List<MusicFolder>
    ): List<Artist> =
        recommendations().getSimilarArtists(artist!!, count, includeNotPresent, musicFolders)

    fun getSimilarTrackIds(
        artistName: String,
        seedTrackIds: List<Long>,
        count: Int,
        musicFolders: List<MusicFolder>,
    ): List<Long> = recommendations().getSimilarTrackIds(artistName, seedTrackIds, count, musicFolders)

    fun getSimilarSongs(mediaFile: MediaFile?, count: Int, musicFolders: List<MusicFolder>): List<MediaFile> =
        recommendations().getSimilarSongs(mediaFile!!, count, musicFolders)

    fun getArtistBio(mediaFile: MediaFile?, locale: Locale?): ArtistBio? = metadata().getArtistBio(mediaFile!!, locale!!)

    fun getArtistBio(artist: Artist?, locale: Locale?): ArtistBio? =
        metadata().getArtistBio(artist!!, locale!!)

    fun getTopSongs(artist: MediaFile?, count: Int, musicFolders: List<MusicFolder>): List<MediaFile> =
        recommendations().getTopSongs(artist!!.name, count, musicFolders)

    fun getTopSongs(artistName: String, count: Int, musicFolders: List<MusicFolder>): List<MediaFile> =
        recommendations().getTopSongs(artistName, count, musicFolders)

    fun getAlbumNotes(mediaFile: MediaFile?): AlbumNotes? = metadata().getAlbumNotes(mediaFile!!)

    fun getAlbumNotes(album: Album?): AlbumNotes? = metadata().getAlbumNotes(album!!)

    fun setMediaFileDao(mediaFileDao: MediaFileRepository) {
        mediaFiles = mediaFileDao
    }

    fun setMediaFileService(mediaFileService: MediaFileService) {
        this.mediaFileService = mediaFileService
    }

    fun setArtistDao(artistDao: ArtistRepository) {
        artists = artistDao
    }

    private fun recommendations() = LastFmRecommendations(mediaFiles, mediaFileService, artists)

    private fun metadata() = LastFmMetadataClient()
}
