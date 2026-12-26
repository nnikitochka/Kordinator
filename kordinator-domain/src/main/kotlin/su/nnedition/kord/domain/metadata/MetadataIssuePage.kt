package su.nnedition.kord.domain.metadata

import kotlinx.serialization.Serializable

@Serializable
data class MetadataIssuePage(
    val items: List<MetadataIssue>,
    val limit: Int,
    val offset: Int,
    val hasMore: Boolean,
)
