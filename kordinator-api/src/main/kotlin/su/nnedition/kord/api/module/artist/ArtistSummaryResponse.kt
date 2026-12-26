package su.nnedition.kord.api.module.artist

import kotlinx.serialization.Serializable

@Serializable
data class ArtistSummaryResponse(
    val id: String,
    val libraryId: Long,
    val name: String,
    val albumCount: Long,
    val trackCount: Long,
)
