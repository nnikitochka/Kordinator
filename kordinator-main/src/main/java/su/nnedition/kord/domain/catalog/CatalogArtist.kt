package su.nnedition.kord.domain.catalog

data class CatalogArtist(
    val libraryId: Long,
    val name: String,
    val albumCount: Long,
    val trackCount: Long,
)

/** Tracks credited to the performer and albums credited to the album artist are separate sets. */
class CatalogArtistDetails(
    val libraryId: Long,
    val name: String,
    val tracks: List<CatalogTrack>,
    ownedTracks: List<CatalogTrack>,
) {
    private val byAlbum = ownedTracks.filter { !it.album.isNullOrBlank() }.groupBy { requireNotNull(it.album) }

    fun summary() = CatalogArtist(libraryId, name, byAlbum.size.toLong(), tracks.size.toLong())

    fun albums(): List<CatalogAlbum> = byAlbum
        .map { (album, entries) -> summarizeAlbum(libraryId, album, entries) }
        .sortedBy { it.name.lowercase() }
}
