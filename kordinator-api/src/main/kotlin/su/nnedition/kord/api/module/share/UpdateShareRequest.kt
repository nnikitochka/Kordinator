package su.nnedition.kord.api.module.share

import kotlinx.serialization.Serializable

@Serializable
data class UpdateShareRequest(
    val description: String? = null,
    val expiresAt: String? = null,
)
