package su.nnedition.kord.domain.catalog

/** Треки, приписанные исполнителю, и альбомы, приписанные исполнителю альбома, образуют отдельные множества. */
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
