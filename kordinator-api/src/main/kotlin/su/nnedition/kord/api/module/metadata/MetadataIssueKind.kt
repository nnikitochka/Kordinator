package su.nnedition.kord.api.module.metadata

import kotlinx.serialization.Serializable

@Serializable
enum class MetadataIssueKind {
    INCOMPLETE_RELEASE_DATE,
    MISSING_COVER,
    MISSING_ALBUM_ARTIST,
}
