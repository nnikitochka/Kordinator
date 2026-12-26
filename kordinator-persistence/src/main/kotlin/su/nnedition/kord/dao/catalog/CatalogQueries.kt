package su.nnedition.kord.dao.catalog

import java.time.LocalDate
import javax.sql.DataSource
import su.nnedition.kord.repository.catalog.CatalogRepository

class CatalogQueries(core: DataSource, ratings: DataSource) : CatalogRepository {
    private val tracks = TrackQueries(core)
    private val albums = AlbumQueries(core, ratings)
    private val artists = ArtistQueries(core)
    private val genres = GenreQueries(core)

    override fun genres(accessibleLibraryIds: Set<Long>?, separators: String) = genres.list(accessibleLibraryIds, separators)

    override fun tracks(libraryId: Long?, query: String?, limit: Int, offset: Int, accessibleLibraryIds: Set<Long>?, genre: String?) =
        tracks.list(libraryId, query, limit, offset, accessibleLibraryIds, genre)

    override fun countTracks(libraryId: Long?, query: String?, accessibleLibraryIds: Set<Long>?, genre: String?) =
        tracks.countTracks(libraryId, query, accessibleLibraryIds, genre)

    override fun track(trackId: Long, accessibleLibraryIds: Set<Long>?) = tracks.track(trackId, accessibleLibraryIds)

    override fun tracksByCoreIds(coreTrackIds: List<Long>, accessibleLibraryIds: Set<Long>?) =
        tracks.tracksByCoreIds(coreTrackIds, accessibleLibraryIds)

    override fun tracksByRelativePaths(paths: Set<String>, accessibleLibraryIds: Set<Long>?) =
        tracks.tracksByRelativePaths(paths, accessibleLibraryIds)

    override fun tracksForAlbum(albumId: Long, accessibleLibraryIds: Set<Long>?) =
        tracks.tracksForAlbum(albumId, accessibleLibraryIds)

    override fun tracksForArtist(artistId: Long, accessibleLibraryIds: Set<Long>?) =
        tracks.tracksForArtist(artistId, accessibleLibraryIds)

    override fun tracksForAlbumOwner(artistId: Long, accessibleLibraryIds: Set<Long>?) =
        tracks.tracksForAlbumOwner(artistId, accessibleLibraryIds)

    override fun albums(
        libraryId: Long?, limit: Int, offset: Int, accessibleLibraryIds: Set<Long>?, sort: String,
        genre: String?, fromYear: Int?, toYear: Int?, releaseWindow: ClosedRange<LocalDate>?,
    ) = albums.list(libraryId, limit, offset, accessibleLibraryIds, sort, genre, fromYear, toYear, releaseWindow)

    override fun countAlbums(
        libraryId: Long?, accessibleLibraryIds: Set<Long>?, genre: String?, fromYear: Int?,
        toYear: Int?, releaseWindow: ClosedRange<LocalDate>?,
    ) = albums.countAlbums(libraryId, accessibleLibraryIds, genre, fromYear, toYear, releaseWindow)

    override fun artist(artistId: Long, accessibleLibraryIds: Set<Long>?) = artists.artist(artistId, accessibleLibraryIds)

    override fun artistPage(libraryId: Long?, limit: Int, offset: Int, accessibleLibraryIds: Set<Long>?, prefix: String?) =
        artists.artistPage(libraryId, limit, offset, accessibleLibraryIds, prefix)
}
