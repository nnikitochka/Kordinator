package su.nnedition.kord.api.module.favorite.artist

import kotlinx.serialization.Serializable

import su.nnedition.kord.api.module.artist.ArtistSummaryResponse

@Serializable
data class FavoriteArtistPage(
    val items: List<ArtistSummaryResponse>,
    val count: Int,
    val total: Long,
    val limit: Int,
    val offset: Int,
)
