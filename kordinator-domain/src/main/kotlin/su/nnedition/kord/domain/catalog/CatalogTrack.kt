package su.nnedition.kord.domain.catalog

import su.nnedition.kord.model.ReleaseDate
import java.time.Instant

data class CatalogTrack(
    val id: Long,
    val libraryId: Long,
    val relativePath: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val discNumber: Int?,
    val trackNumber: Int?,
    val year: Int?,
    val genre: String?,
    val durationSeconds: Int,
    val sizeBytes: Long,
    val modifiedAt: Instant?,
    val releaseDate: ReleaseDate? = ReleaseDate.fromYear(year),
    val accentColor: String? = null,
    val artists: List<String> = listOfNotNull(artist),
    val albumId: Long? = null,
    val artistIds: List<Long> = emptyList(),
    val albumArtistId: Long? = null,
)
