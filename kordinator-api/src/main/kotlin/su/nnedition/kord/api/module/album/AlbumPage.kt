package su.nnedition.kord.api.module.album

import kotlinx.serialization.Serializable

@Serializable
data class AlbumPage(
    val items: List<AlbumSummaryResponse>,
    val count: Int,
    val total: Long,
    val limit: Int,
    val offset: Int,
)
