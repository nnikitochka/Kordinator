package su.nnedition.kord.dao.playlist

import java.time.Instant

internal data class StoredPlaylist(
    val id: Long,
    val name: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val visibility: String,
    val description: String?,
    val trackIds: List<Long>,
)
