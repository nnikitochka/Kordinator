package su.nnedition.kord.api.module.share

import kotlinx.serialization.Serializable

@Serializable
data class CreateShareRequest(
    val trackIds: List<Long> = emptyList(),
    val description: String? = null,
    val expiresAt: String? = null,
)
