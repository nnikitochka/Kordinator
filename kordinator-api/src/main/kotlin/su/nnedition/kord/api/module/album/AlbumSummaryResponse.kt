package su.nnedition.kord.api.module.album

import kotlinx.serialization.Serializable

@Serializable
data class AlbumSummaryResponse(
    val id: String,
    val libraryId: Long,
    val name: String,
    val artist: String?,
    val year: Int?,
    val genre: String?,
    val trackCount: Long,
    val durationSeconds: Long,
    val releaseDate: String? = null,
    val artistId: String? = null,
)
