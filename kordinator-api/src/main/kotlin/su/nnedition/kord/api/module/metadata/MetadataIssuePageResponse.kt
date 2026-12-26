package su.nnedition.kord.api.module.metadata

import kotlinx.serialization.Serializable

@Serializable
data class MetadataIssuePageResponse(
    val items: List<MetadataIssueResponse>,
    val limit: Int,
    val offset: Int,
    val hasMore: Boolean,
)
