package su.nnedition.kord.domain.metadata

import kotlinx.serialization.Serializable

@Serializable
data class MetadataIssue(
    val trackId: Int,
    val directoryId: Int,
    val libraryId: Int,
    val relativePath: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val releaseDate: String?,
    val issueTypes: List<MetadataIssueType>,
)
