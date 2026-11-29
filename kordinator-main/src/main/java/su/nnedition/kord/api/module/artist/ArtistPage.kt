package su.nnedition.kord.api.module.artist

import kotlinx.serialization.Serializable

@Serializable
data class ArtistPage(
    val items: List<ArtistSummaryResponse>,
    val count: Int,
    val total: Long,
    val limit: Int,
    val offset: Int,
)
