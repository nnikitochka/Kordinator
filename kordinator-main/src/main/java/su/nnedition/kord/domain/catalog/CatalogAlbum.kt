package su.nnedition.kord.domain.catalog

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

data class CatalogAlbumDetails(val album: CatalogAlbum, val tracks: List<CatalogTrack>)

/** Собирает сводку из уже отобранных треков, сохраняя их порядок и область доступа. */
internal fun summarizeAlbum(libraryId: Long, name: String, tracks: List<CatalogTrack>): CatalogAlbum {
    val first = tracks.first()
    val releaseDate = ReleaseDate.mostCommon(tracks.map { it.releaseDate })
    return CatalogAlbum(
        libraryId = libraryId,
        name = name,
        artist = first.albumArtist ?: first.artist,
        year = releaseDate?.year,
        genre = tracks.firstNotNullOfOrNull { it.genre },
        trackCount = tracks.size.toLong(),
        durationSeconds = tracks.sumOf { it.durationSeconds.toLong() },
        releaseDate = releaseDate,
    )
}
