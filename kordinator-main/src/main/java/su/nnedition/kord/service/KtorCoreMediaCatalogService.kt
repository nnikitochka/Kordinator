package su.nnedition.kord.service

import java.time.LocalDate
import javax.sql.DataSource
import su.nnedition.kord.domain.catalog.CatalogArtistDetails
import su.nnedition.kord.domain.catalog.CatalogAlbumDetails
import su.nnedition.kord.domain.catalog.CatalogGenre
import su.nnedition.kord.dao.catalog.AlbumQueries
import su.nnedition.kord.dao.catalog.ArtistQueries
import su.nnedition.kord.dao.catalog.GenreQueries
import su.nnedition.kord.dao.catalog.TrackQueries
import su.nnedition.kord.domain.catalog.CatalogAlbum
import su.nnedition.kord.domain.catalog.CatalogArtist
import su.nnedition.kord.domain.catalog.CatalogTrack
import su.nnedition.kord.domain.catalog.summarizeAlbum

/** Reads catalog metadata and stable track IDs from Kordinator's core media tables. */
class KtorCoreMediaCatalogService(
    coreDataSource: DataSource,
    ktorDataSource: DataSource,
) {
    private val trackQueries = TrackQueries(coreDataSource)
    private val albumQueries = AlbumQueries(coreDataSource, ktorDataSource)
    private val artistQueries = ArtistQueries(coreDataSource)
    private val genreQueries = GenreQueries(coreDataSource)

    fun genres(accessibleLibraryIds: Set<Long>?, separators: String): List<CatalogGenre> =
        genreQueries.genres(accessibleLibraryIds, separators)

    fun tracks(
        libraryId: Long?,
        query: String?,
        limit: Int,
        offset: Int,
        accessibleLibraryIds: Set<Long>? = null,
        genre: String? = null,
    ): List<CatalogTrack> =
        trackQueries.tracks(libraryId, query, limit, offset, accessibleLibraryIds, genre)

    fun countTracks(
        libraryId: Long?,
        query: String?,
        accessibleLibraryIds: Set<Long>? = null,
        genre: String? = null,
    ): Long =
        trackQueries.countTracks(libraryId, query, accessibleLibraryIds, genre)

    fun track(trackId: Long, accessibleLibraryIds: Set<Long>? = null): CatalogTrack? =
        trackQueries.track(trackId, accessibleLibraryIds)

    fun tracksByCoreIds(coreTrackIds: List<Long>, accessibleLibraryIds: Set<Long>? = null): List<CatalogTrack> =
        trackQueries.tracksByCoreIds(coreTrackIds, accessibleLibraryIds)

    fun tracksByRelativePaths(paths: Set<String>, accessibleLibraryIds: Set<Long>? = null): Map<String, List<CatalogTrack>> =
        trackQueries.tracksByRelativePaths(paths, accessibleLibraryIds)

    fun tracksForAlbum(libraryId: Long, album: String, accessibleLibraryIds: Set<Long>? = null): List<CatalogTrack> =
        trackQueries.tracksForAlbum(libraryId, album, accessibleLibraryIds)

    fun tracksForArtist(libraryId: Long, artist: String, accessibleLibraryIds: Set<Long>? = null): List<CatalogTrack> =
        trackQueries.tracksForArtist(libraryId, artist, accessibleLibraryIds)

    fun tracksForAlbumOwner(libraryId: Long, artist: String, accessibleLibraryIds: Set<Long>? = null): List<CatalogTrack> =
        trackQueries.tracksForAlbumOwner(libraryId, artist, accessibleLibraryIds)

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
        albumQueries.albums(libraryId, limit, offset, accessibleLibraryIds, sort, genre, fromYear, toYear, releaseWindow)

    fun countAlbums(
        libraryId: Long?,
        accessibleLibraryIds: Set<Long>? = null,
        genre: String? = null,
        fromYear: Int? = null,
        toYear: Int? = null,
        releaseWindow: ClosedRange<LocalDate>? = null,
    ): Long =
        albumQueries.countAlbums(libraryId, accessibleLibraryIds, genre, fromYear, toYear, releaseWindow)

    fun artistPage(
        libraryId: Long?,
        limit: Int,
        offset: Int,
        accessibleLibraryIds: Set<Long>? = null,
        prefix: String? = null,
    ): Pair<List<CatalogArtist>, Long> =
        artistQueries.artistPage(libraryId, limit, offset, accessibleLibraryIds, prefix)
}
