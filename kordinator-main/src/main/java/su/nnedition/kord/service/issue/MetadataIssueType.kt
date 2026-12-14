package su.nnedition.kord.service.issue

import kotlinx.serialization.Serializable

@Serializable
enum class MetadataIssueType {
    INCOMPLETE_RELEASE_DATE,
    MISSING_COVER,
    MISSING_ALBUM_ARTIST,
}
