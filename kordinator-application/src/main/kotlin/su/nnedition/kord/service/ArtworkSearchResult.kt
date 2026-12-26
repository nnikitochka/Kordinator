package su.nnedition.kord.service

import kotlinx.serialization.Serializable

@Serializable
data class ArtworkSearchResult(val imageUrl: String, val artist: String, val album: String)
