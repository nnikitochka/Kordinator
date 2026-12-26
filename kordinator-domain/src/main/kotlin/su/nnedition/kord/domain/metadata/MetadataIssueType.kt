package su.nnedition.kord.domain.metadata

import kotlinx.serialization.Serializable

@Serializable
enum class MetadataIssueType {
    INCOMPLETE_RELEASE_DATE,
    MISSING_COVER,
    MISSING_ALBUM_ARTIST,
}
