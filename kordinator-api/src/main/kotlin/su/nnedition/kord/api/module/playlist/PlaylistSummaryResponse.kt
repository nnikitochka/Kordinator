package su.nnedition.kord.api.module.playlist

import kotlinx.serialization.Serializable

@Serializable
data class PlaylistSummaryResponse(
    val id: Long,
    val name: String,
    val createdAt: String,
    val updatedAt: String,
    val trackCount: Int,
    val visibility: String,
    val description: String?,
)
