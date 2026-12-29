package su.nnedition.kord.domain.user

import java.time.Instant

data class ClientPlayer(
    val id: String,
    val userId: Long?,
    val username: String?,
    val info: PlayerInfo,
    val createdAt: Instant,
    val lastSeenAt: Instant,
    val enabled: Boolean,
    val sessionActive: Boolean,
)
