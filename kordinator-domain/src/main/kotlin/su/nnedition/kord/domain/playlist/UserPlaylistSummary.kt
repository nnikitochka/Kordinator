package su.nnedition.kord.domain.playlist

import java.time.Instant

data class UserPlaylistSummary(
    val id: Long,
    val name: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val trackCount: Int,
    val visibility: String = "PRIVATE",
    val description: String? = null,
)
