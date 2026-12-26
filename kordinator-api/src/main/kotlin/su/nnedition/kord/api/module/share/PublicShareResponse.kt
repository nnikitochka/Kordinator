package su.nnedition.kord.api.module.share

import kotlinx.serialization.Serializable

@Serializable
data class PublicShareResponse(
    val description: String?,
    val expiresAt: String?,
    val tracks: List<PublicShareTrackResponse>,
)
