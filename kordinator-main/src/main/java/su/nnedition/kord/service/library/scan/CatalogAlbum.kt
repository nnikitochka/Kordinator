package su.nnedition.kord.service.library.scan

import su.nnedition.kord.model.ReleaseDate

data class CatalogAlbum(
    val libraryId: Long,
    val name: String,
    val artist: String?,
    val year: Int?,
    val genre: String?,
    val trackCount: Long,
    val durationSeconds: Long,
    val releaseDate: ReleaseDate? = ReleaseDate.fromYear(year),
)