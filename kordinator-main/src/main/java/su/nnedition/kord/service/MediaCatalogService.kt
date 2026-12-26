package su.nnedition.kord.service

import java.time.LocalDate
import su.nnedition.kord.dao.catalog.CatalogQueries
import su.nnedition.kord.domain.catalog.CatalogAlbum
import su.nnedition.kord.domain.catalog.CatalogAlbumDetails
import su.nnedition.kord.domain.catalog.CatalogArtist
import su.nnedition.kord.domain.catalog.CatalogArtistDetails
import su.nnedition.kord.domain.catalog.CatalogGenre
import su.nnedition.kord.domain.catalog.CatalogTrack
import su.nnedition.kord.domain.catalog.summarizeAlbum

/** Читает метаданные каталога и стабильные идентификаторы треков из основных медиатаблиц Kordinator. */
class MediaCatalogService(
    private val queries: CatalogQueries,
) {
    fun genres(accessibleLibraryIds: Set<Long>?, separators: String): List<CatalogGenre> =
        queries.genres.list(accessibleLibraryIds, separators)

    fun tracks(
        libraryId: Long?,
        query: String?,
        limit: Int,
        offset: Int,
        accessibleLibraryIds: Set<Long>? = null,
        genre: String? = null,
    ): List<CatalogTrack> =
        queries.tracks.list(libraryId, query, limit, offset, accessibleLibraryIds, genre)

    fun countTracks(
        libraryId: Long?,
        query: String?,
        accessibleLibraryIds: Set<Long>? = null,
        genre: String? = null,
    ): Long =
        queries.tracks.countTracks(libraryId, query, accessibleLibraryIds, genre)

    fun track(trackId: Long, accessibleLibraryIds: Set<Long>? = null): CatalogTrack? =
        queries.tracks.track(trackId, accessibleLibraryIds)

    fun tracksByCoreIds(coreTrackIds: List<Long>, accessibleLibraryIds: Set<Long>? = null): List<CatalogTrack> =
        queries.tracks.tracksByCoreIds(coreTrackIds, accessibleLibraryIds)

    fun tracksByRelativePaths(paths: Set<String>, accessibleLibraryIds: Set<Long>? = null): Map<String, List<CatalogTrack>> =
        queries.tracks.tracksByRelativePaths(paths, accessibleLibraryIds)

    fun tracksForAlbum(libraryId: Long, album: String, accessibleLibraryIds: Set<Long>? = null): List<CatalogTrack> =
        queries.tracks.tracksForAlbum(libraryId, album, accessibleLibraryIds)

    fun tracksForArtist(libraryId: Long, artist: String, accessibleLibraryIds: Set<Long>? = null): List<CatalogTrack> =
        queries.tracks.tracksForArtist(libraryId, artist, accessibleLibraryIds)

    fun tracksForAlbumOwner(libraryId: Long, artist: String, accessibleLibraryIds: Set<Long>? = null): List<CatalogTrack> =
        queries.tracks.tracksForAlbumOwner(libraryId, artist, accessibleLibraryIds)

    fun album(libraryId: Long, name: String, accessibleLibraryIds: Set<Long>? = null): CatalogAlbum? =
        albumDetails(libraryId, name, accessibleLibraryIds)?.album

    fun albumDetails(libraryId: Long, name: String, accessibleLibraryIds: Set<Long>? = null): CatalogAlbumDetails? {
        val tracks = tracksForAlbum(libraryId, name, accessibleLibraryIds)
        if (tracks.isEmpty()) return null
        return CatalogAlbumDetails(summarizeAlbum(libraryId, name, tracks), tracks)
    }

    fun artist(libraryId: Long, name: String, accessibleLibraryIds: Set<Long>? = null): CatalogArtist? =
        artistDetails(libraryId, name, accessibleLibraryIds)?.summary()

    fun artistDetails(libraryId: Long, name: String, accessibleLibraryIds: Set<Long>? = null): CatalogArtistDetails? {
        val performerTracks = tracksForArtist(libraryId, name, accessibleLibraryIds)
        val ownedTracks = tracksForAlbumOwner(libraryId, name, accessibleLibraryIds)
        if (performerTracks.isEmpty() && ownedTracks.isEmpty()) return null
        return CatalogArtistDetails(libraryId, name, performerTracks, ownedTracks)
    }

    fun albums(
        libraryId: Long?,
        limit: Int,
        offset: Int,
        accessibleLibraryIds: Set<Long>? = null,
        sort: String = "name",
        genre: String? = null,
        fromYear: Int? = null,
        toYear: Int? = null,
        releaseWindow: ClosedRange<LocalDate>? = null,
    ): List<CatalogAlbum> =
        queries.albums.list(libraryId, limit, offset, accessibleLibraryIds, sort, genre, fromYear, toYear, releaseWindow)

    fun countAlbums(
        libraryId: Long?,
        accessibleLibraryIds: Set<Long>? = null,
        genre: String? = null,
        fromYear: Int? = null,
        toYear: Int? = null,
        releaseWindow: ClosedRange<LocalDate>? = null,
    ): Long =
        queries.albums.countAlbums(libraryId, accessibleLibraryIds, genre, fromYear, toYear, releaseWindow)

    fun artistPage(
        libraryId: Long?,
        limit: Int,
        offset: Int,
        accessibleLibraryIds: Set<Long>? = null,
        prefix: String? = null,
    ): Pair<List<CatalogArtist>, Long> =
        queries.artists.artistPage(libraryId, limit, offset, accessibleLibraryIds, prefix)
}
