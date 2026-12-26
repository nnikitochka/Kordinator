package su.nnedition.kord.domain.sharing

import java.time.Instant

data class ShareRecord(
    val id: Long,
    val ownerId: Long,
    val description: String?,
    val createdAt: Instant,
    val expiresAt: Instant?,
    val visitCount: Long,
    val lastVisitedAt: Instant?,
    val trackIds: List<Long>,
    val token: String? = null,
)
