package su.nnedition.kord.repository.catalog

import java.time.LocalDate
import su.nnedition.kord.domain.catalog.CatalogAlbum
import su.nnedition.kord.domain.catalog.CatalogArtist
import su.nnedition.kord.domain.catalog.CatalogGenre
import su.nnedition.kord.domain.catalog.CatalogTrack

/** Чтение каталога в пределах заданной области библиотек; null разрешает все библиотеки, пустое множество — ни одной. */
interface CatalogRepository {
    fun genres(accessibleLibraryIds: Set<Long>?, separators: String): List<CatalogGenre>

    fun tracks(libraryId: Long?, query: String?, limit: Int, offset: Int, accessibleLibraryIds: Set<Long>?, genre: String?): List<CatalogTrack>

    fun countTracks(libraryId: Long?, query: String?, accessibleLibraryIds: Set<Long>?, genre: String?): Long

    fun track(trackId: Long, accessibleLibraryIds: Set<Long>?): CatalogTrack?

    fun tracksByCoreIds(coreTrackIds: List<Long>, accessibleLibraryIds: Set<Long>?): List<CatalogTrack>

    fun tracksByRelativePaths(paths: Set<String>, accessibleLibraryIds: Set<Long>?): Map<String, List<CatalogTrack>>

    fun tracksForAlbum(albumId: Long, accessibleLibraryIds: Set<Long>?): List<CatalogTrack>

    fun tracksForArtist(artistId: Long, accessibleLibraryIds: Set<Long>?): List<CatalogTrack>

    fun tracksForAlbumOwner(artistId: Long, accessibleLibraryIds: Set<Long>?): List<CatalogTrack>

    fun albums(
        libraryId: Long?, limit: Int, offset: Int, accessibleLibraryIds: Set<Long>?, sort: String,
        genre: String?, fromYear: Int?, toYear: Int?, releaseWindow: ClosedRange<LocalDate>?,
    ): List<CatalogAlbum>

    fun countAlbums(
        libraryId: Long?, accessibleLibraryIds: Set<Long>?, genre: String?, fromYear: Int?,
        toYear: Int?, releaseWindow: ClosedRange<LocalDate>?,
    ): Long

    fun artist(artistId: Long, accessibleLibraryIds: Set<Long>?): CatalogArtist?

    fun artistPage(libraryId: Long?, limit: Int, offset: Int, accessibleLibraryIds: Set<Long>?, prefix: String?): Pair<List<CatalogArtist>, Long>
}
