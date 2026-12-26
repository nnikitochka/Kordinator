package su.nnedition.kord.domain.playlist

import java.time.Instant

data class StoredPlaylist(
    val id: Long,
    val name: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val visibility: String,
    val description: String?,
    val trackIds: List<Long>,
)
