package su.nnedition.kord.service.library.scan

data class CatalogArtist(
    val libraryId: Long,
    val name: String,
    val albumCount: Long,
    val trackCount: Long,
)