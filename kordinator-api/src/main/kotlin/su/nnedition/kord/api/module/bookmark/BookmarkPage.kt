package su.nnedition.kord.api.module.bookmark

import kotlinx.serialization.Serializable

@Serializable
data class BookmarkPage(
    val items: List<BookmarkResponse>,
    val count: Int,
)
