package su.nnedition.kord.domain.catalog

data class CatalogArtist(
    val libraryId: Long,
    val name: String,
    val albumCount: Long,
    val trackCount: Long,
)
