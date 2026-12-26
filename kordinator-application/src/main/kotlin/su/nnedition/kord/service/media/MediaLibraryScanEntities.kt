package su.nnedition.kord.service.media

import su.nnedition.kord.repository.media.AlbumRepository
import su.nnedition.kord.repository.media.ArtistRepository
import su.nnedition.kord.domain.Artist
import su.nnedition.kord.domain.CoverArt
import su.nnedition.kord.domain.CoverArt.EntityType
import su.nnedition.kord.domain.Genres
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.service.CoverArtService
import su.nnedition.kord.service.SettingsService
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Формирует сводные данные об исполнителях, альбомах и жанрах, собранные при сканировании. */
internal class MediaLibraryScanEntities(
    private val settingsService: SettingsService,
    private val mediaFileService: MediaFileService,
    private val coverArtService: CoverArtService,
    private val albumDao: AlbumRepository,
    private val artistDao: ArtistRepository
) {
    fun updateGenres(file: MediaFile, genres: Genres) {
        val genre = file.genre ?: return
        when {
            file.isAlbum -> genres.incrementAlbumCount(genre, settingsService.getGenreSeparators())
            file.isAudio -> genres.incrementSongCount(genre, settingsService.getGenreSeparators())
        }
    }

    fun updateAlbumAndArtist(file: MediaFile, musicFolder: MusicFolder, state: MediaLibraryScanState) {
        val lastScanned = state.statistics.getScanDate()!!
        updateAlbum(file, lastScanned, state)
        updateArtist(file, musicFolder, lastScanned, state)
    }

    private fun updateAlbum(file: MediaFile, lastScanned: Instant, state: MediaLibraryScanState) {
        if (!file.isAudio || file.albumName.isNullOrBlank()) return
        if (file.albumId == null) mediaFileService.updateMediaFile(file)
        val albumId = requireNotNull(file.albumId)
        val album = state.albums.computeIfAbsent(albumId) { id ->
            checkNotNull(albumDao.getAlbum(id)).apply {
                duration = 0.0
                songCount = 0
                this.lastScanned = lastScanned
                isPresent = true
                artist?.takeIf { it.isNotBlank() }?.let { owner ->
                    state.albumCounts.computeIfAbsent(owner) { AtomicInteger(0) }.incrementAndGet()
                }
            }
        }
        file.duration?.let(album::incrementDuration)
        album.incrementSongCount()
        file.musicBrainzReleaseId?.let { album.musicBrainzReleaseId = it }
        file.year?.let { album.year = it }
        file.genre?.let { album.genre = it }
        if (album.art == null) {
            mediaFileService.getParentOf(file, true)?.let { parent ->
                val art = coverArtService.get(EntityType.MEDIA_FILE, parent.id!!)
                if (CoverArt.NULL_ART != art) {
                    album.art = CoverArt(-1, EntityType.ALBUM, art.path, art.folderId, false)
                }
            }
        }
        if (!album.artist.isNullOrBlank() && album.artist != file.albumArtist) {
            file.albumArtist = album.artist
            mediaFileService.updateMediaFile(file)
        }
    }

    private fun updateArtist(file: MediaFile, musicFolder: MusicFolder, lastScanned: Instant, state: MediaLibraryScanState) {
        val albumArtist = file.albumArtist
        if (albumArtist.isNullOrBlank() || !file.isAudio) return

        val firstEncounter = AtomicBoolean(false)
        val artist = state.artists.compute(albumArtist) { key, existing ->
            var result = existing ?: artistDao.getArtist(key)
            if (result == null) result = Artist().apply { name = key }
            val currentCount = result.name?.let { state.albumCounts[it]?.get() } ?: 0
            result.albumCount = maxOf(currentCount, result.albumCount ?: 0)
            firstEncounter.set(lastScanned != result.lastScanned)
            result.lastScanned = lastScanned
            result.isPresent = true
            result
        }!!

        if (artist.art == null) {
            mediaFileService.getParentOf(file, true)?.let { parent ->
                val art = coverArtService.get(EntityType.MEDIA_FILE, parent.id!!)
                if (CoverArt.NULL_ART != art) {
                    artist.art = CoverArt(-1, EntityType.ARTIST, art.path, art.folderId, false)
                }
            }
        }
        if (firstEncounter.get()) artist.folderId = musicFolder.id
    }
}
