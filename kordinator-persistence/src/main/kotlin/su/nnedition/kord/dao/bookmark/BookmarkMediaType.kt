package su.nnedition.kord.dao.bookmark

internal enum class BookmarkMediaType(val table: String, val mediaIdColumn: String) {
    TRACK("track_bookmark", "track_id"),
    VIDEO("video_bookmark", "video_id"),
}
