package su.nnedition.kord.service

import java.time.Instant
import su.nnedition.kord.service.library.scan.CatalogTrack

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
