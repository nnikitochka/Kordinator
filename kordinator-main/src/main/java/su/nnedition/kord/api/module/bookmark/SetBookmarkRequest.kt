package su.nnedition.kord.api.module.bookmark

import kotlinx.serialization.Serializable

@Serializable
data class SetBookmarkRequest(
    val positionMillis: Long,
    val comment: String? = null,
)
