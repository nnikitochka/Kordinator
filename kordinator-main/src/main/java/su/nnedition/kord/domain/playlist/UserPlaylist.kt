package su.nnedition.kord.domain.playlist

import java.time.Instant
import su.nnedition.kord.domain.catalog.CatalogTrack

data class UserPlaylist(
    val id: Long,
    val name: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val tracks: List<CatalogTrack>,
    val visibility: String = "PRIVATE",
    val description: String? = null,
)

data class UserPlaylistSummary(
    val id: Long,
    val name: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val trackCount: Int,
    val visibility: String = "PRIVATE",
    val description: String? = null,
)
