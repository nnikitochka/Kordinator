package su.nnedition.kord.api.module.metadata

import kotlinx.serialization.Serializable

@Serializable
data class TrackExternalMetadataResponse(
    val trackId: Long,
    val artist: ArtistExternalMetadataResponse?,
    val album: AlbumExternalMetadataResponse?,
)
