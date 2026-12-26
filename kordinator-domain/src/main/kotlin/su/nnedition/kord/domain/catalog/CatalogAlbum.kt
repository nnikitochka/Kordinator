package su.nnedition.kord.domain.catalog

import su.nnedition.kord.model.ReleaseDate

data class CatalogAlbum(
    val id: Long,
    val libraryId: Long,
    val name: String,
    val artist: String?,
    val year: Int?,
    val genre: String?,
    val trackCount: Long,
    val durationSeconds: Long,
    val releaseDate: ReleaseDate? = ReleaseDate.fromYear(year),
    val artistId: Long? = null,
)

/** Собирает сводку из уже отобранных треков, сохраняя их порядок и область доступа. */
fun summarizeAlbum(tracks: List<CatalogTrack>): CatalogAlbum {
    val first = tracks.first()
    val releaseDate = ReleaseDate.mostCommon(tracks.map { it.releaseDate })
    return CatalogAlbum(
        id = requireNotNull(first.albumId),
        libraryId = first.libraryId,
        name = requireNotNull(first.album),
        artist = first.albumArtist?.trim()?.ifEmpty { null } ?: first.artist?.trim()?.ifEmpty { null },
        year = releaseDate?.year,
        genre = tracks.firstNotNullOfOrNull { it.genre },
        trackCount = tracks.size.toLong(),
        durationSeconds = tracks.sumOf { it.durationSeconds.toLong() },
        releaseDate = releaseDate,
        artistId = first.albumArtistId,
    )
}
