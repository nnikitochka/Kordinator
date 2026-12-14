package su.nnedition.kord.service.issue

import kotlinx.serialization.Serializable

@Serializable
data class MetadataIssuePage(
    val items: List<MetadataIssue>,
    val limit: Int,
    val offset: Int,
    val hasMore: Boolean,
)
