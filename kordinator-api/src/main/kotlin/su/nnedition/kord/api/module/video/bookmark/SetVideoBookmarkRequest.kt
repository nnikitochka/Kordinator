package su.nnedition.kord.api.module.video.bookmark

import kotlinx.serialization.Serializable

@Serializable
data class SetVideoBookmarkRequest(val positionMillis: Long, val comment: String? = null)
