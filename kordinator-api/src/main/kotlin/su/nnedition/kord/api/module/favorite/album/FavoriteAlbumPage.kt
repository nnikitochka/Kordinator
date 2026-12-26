package su.nnedition.kord.api.module.favorite.album

import kotlinx.serialization.Serializable

import su.nnedition.kord.api.module.album.AlbumSummaryResponse

@Serializable
data class FavoriteAlbumPage(
    val items: List<AlbumSummaryResponse>,
    val count: Int,
    val total: Long,
    val limit: Int,
    val offset: Int,
)
