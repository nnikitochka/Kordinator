package su.nnedition.kord.domain.catalog

/** Треки, приписанные исполнителю, и альбомы, приписанные исполнителю альбома, образуют отдельные множества. */
class CatalogArtistDetails(
    val id: Long,
    val libraryId: Long,
    val name: String,
    val tracks: List<CatalogTrack>,
    ownedTracks: List<CatalogTrack>,
) {
    private val byAlbum = ownedTracks.filter { it.albumId != null }.groupBy { it.albumId }

    fun summary() = CatalogArtist(id, libraryId, name, byAlbum.size.toLong(), tracks.size.toLong())

    fun albums(): List<CatalogAlbum> = byAlbum
        .values.map(::summarizeAlbum)
        .sortedBy { it.name.lowercase() }
}
