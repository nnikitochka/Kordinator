package su.nnedition.kord.api.module.video.bookmark

import kotlinx.serialization.Serializable

@Serializable
data class VideoBookmarkPage(val items: List<VideoBookmarkResponse>, val count: Int)
