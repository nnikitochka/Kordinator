package su.nnedition.kord.api.module.artwork

import kotlinx.serialization.Serializable

@Serializable
data class ArtworkSelectionRequest(
    val artist: String?,
    val album: String?,
    val imageUrl: String,
)
