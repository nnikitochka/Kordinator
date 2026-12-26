package su.nnedition.kord.api.module.artwork

import kotlinx.serialization.Serializable

@Serializable
data class ArtworkSearchResponse(val imageUrl: String, val artist: String, val album: String)
