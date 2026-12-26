package su.nnedition.kord.service.lastfm

import de.umass.lastfm.Artist as LastFmArtist
import de.umass.lastfm.Track
import org.apache.commons.lang.StringUtils
import su.nnedition.kord.repository.media.ArtistRepository
import su.nnedition.kord.repository.media.MediaFileRepository
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.service.media.MediaFileService
import org.slf4j.LoggerFactory
import su.nnedition.kord.domain.Artist
import java.util.Collections

/** Сопоставляет рекомендации Last.fm с доступными элементами локальной библиотеки. */
internal class LastFmRecommendations(
    private val mediaFileDao: MediaFileRepository,
    private val mediaFileService: MediaFileService,
    private val artistDao: ArtistRepository
) {
    fun getSimilarArtists(
        mediaFile: MediaFile?,
        count: Int,
        includeNotPresent: Boolean,
        musicFolders: List<MusicFolder>
    ): List<MediaFile> {
        val result = ArrayList<MediaFile>()
        if (mediaFile == null) return result
        val artistName = mediaFile.lastFmArtistName()
        try {
            val similarArtists = LastFmArtist.getSimilar(canonicalArtistName(artistName), LAST_FM_API_KEY)
            for (lastFmArtist in similarArtists) {
                val similarArtist = mediaFileDao.getArtistByName(lastFmArtist.name, musicFolders)
                if (similarArtist != null) {
                    result.add(similarArtist)
                    if (result.size == count) return result
                }
            }
            if (includeNotPresent) {
                for (lastFmArtist in similarArtists) {
                    if (mediaFileDao.getArtistByName(lastFmArtist.name, musicFolders) == null) {
                        result.add(MediaFile().apply {
                            id = -1
                            artist = lastFmArtist.name
                        })
                        if (result.size == count) return result
                    }
                }
            }
        } catch (failure: Throwable) {
            log.warn("Failed to find similar artists for {}", artistName, failure)
        }
        return result
    }

    fun getSimilarArtists(
        artist: Artist,
        count: Int,
        includeNotPresent: Boolean,
        musicFolders: List<MusicFolder>
    ): List<Artist> = getSimilarArtists(artist.name, count, includeNotPresent, musicFolders)

    private fun getSimilarArtists(
        artistName: String?,
        count: Int,
        includeNotPresent: Boolean,
        musicFolders: List<MusicFolder>,
    ): List<Artist> {
        val result = ArrayList<Artist>()
        try {
            val similarArtists = LastFmArtist.getSimilar(canonicalArtistName(artistName), LAST_FM_API_KEY)
            for (lastFmArtist in similarArtists) {
                val similarArtist = artistDao.getArtist(lastFmArtist.name, musicFolders)
                if (similarArtist != null) {
                    result.add(similarArtist)
                    if (result.size == count) return result
                }
            }
            if (includeNotPresent) {
                for (lastFmArtist in similarArtists) {
                    if (artistDao.getArtist(lastFmArtist.name!!) == null) {
                        result.add(Artist(id = -1, name = lastFmArtist.name))
                        if (result.size == count) return result
                    }
                }
            }
        } catch (failure: Throwable) {
            log.warn("Failed to find similar artists for {}", artistName, failure)
        }
        return result
    }

    fun getSimilarTrackIds(
        artistName: String,
        seedTrackIds: List<Long>,
        count: Int,
        musicFolders: List<MusicFolder>,
    ): List<Long> {
        if (count <= 0 || musicFolders.isEmpty()) return emptyList()

        // В каталоге есть гостевые исполнители, которых старый ArtistRepository не хранит.
        val trackIds = seedTrackIds.toMutableSet()
        val similarArtists = getSimilarArtists(artistName, 100, false, musicFolders).mapNotNull { it.name }
        for (name in (listOf(artistName) + similarArtists).distinct()) {
            mediaFileDao.getSongsByArtist(name, 0, 1000, musicFolders)
                .mapNotNullTo(trackIds) { it.id?.toLong() }
        }
        return trackIds.shuffled().take(count)
    }

    fun getSimilarSongs(mediaFile: MediaFile, count: Int, musicFolders: List<MusicFolder>): List<MediaFile> {
        val similarSongs = ArrayList<MediaFile>()
        val artistName = mediaFile.lastFmArtistName()
        val artist = mediaFileDao.getArtistByName(artistName!!, musicFolders)
        if (artist != null) similarSongs.addAll(mediaFileService.getRandomSongsForParent(artist, count))
        for (similarArtist in getSimilarArtists(mediaFile, 100, false, musicFolders)) {
            similarSongs.addAll(mediaFileService.getRandomSongsForParent(similarArtist, count))
        }
        Collections.shuffle(similarSongs)
        return similarSongs.subList(0, minOf(count, similarSongs.size))
    }

    fun getTopSongs(artistName: String?, count: Int, musicFolders: List<MusicFolder>): List<MediaFile> {
        try {
            if (StringUtils.isBlank(artistName) || count <= 0) return emptyList()
            val result = ArrayList<MediaFile>()
            for (topTrack: Track in LastFmArtist.getTopTracks(artistName, LAST_FM_API_KEY)) {
                val song = mediaFileDao.getSongByArtistAndTitle(artistName, topTrack.name, musicFolders)
                if (song != null) {
                    result.add(song)
                    if (result.size == count) return result
                }
            }
            return result
        } catch (failure: Throwable) {
            log.warn("Failed to find top songs for {}", artistName, failure)
            return emptyList()
        }
    }

    private fun canonicalArtistName(artistName: String?): String? = LastFmMetadataClient().canonicalArtistName(artistName)

    companion object {
        private val log = LoggerFactory.getLogger(LastFmRecommendations::class.java)
    }
}
