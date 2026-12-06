package su.nnedition.kord.service

/** Shared validation and resume-position policy for audio and video bookmarks. */
internal object BookmarkProgressPolicy {
    private const val END_BOOKMARK_WINDOW_MILLIS = 60_000L

    fun validate(positionMillis: Long, comment: String?) {
        require(positionMillis >= 0) { "Bookmark position must be non-negative" }
        require(comment == null || comment.length <= 1024) { "Bookmark comment must be at most 1024 characters" }
    }

    fun shouldDeleteAtEnd(durationMillis: Long, positionMillis: Long): Boolean =
        durationMillis > 0 && durationMillis - positionMillis < END_BOOKMARK_WINDOW_MILLIS
}
