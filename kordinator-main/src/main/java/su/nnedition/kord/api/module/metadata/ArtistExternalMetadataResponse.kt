package su.nnedition.kord.api.module.metadata

import kotlinx.serialization.Serializable

@Serializable
data class ArtistExternalMetadataResponse(
    val biography: String?,
    val musicBrainzId: String?,
    val lastFmUrl: String?,
    val smallImageUrl: String?,
    val mediumImageUrl: String?,
    val largeImageUrl: String?,
)
