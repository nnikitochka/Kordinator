package su.nnedition.kord.api.module.metadata

import kotlinx.serialization.Serializable

@Serializable
data class AlbumExternalMetadataResponse(
    val notes: String?,
    val musicBrainzId: String?,
    val lastFmUrl: String?,
    val smallImageUrl: String?,
    val mediumImageUrl: String?,
    val largeImageUrl: String?,
)
