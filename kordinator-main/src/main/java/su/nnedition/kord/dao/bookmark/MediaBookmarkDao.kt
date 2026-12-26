package su.nnedition.kord.dao.bookmark

import javax.sql.DataSource

/** Shared JDBC persistence for per-user media resume positions. */
class MediaBookmarkDao(dataSource: DataSource) {
    internal val tracks = MediaBookmarkStore(dataSource, BookmarkMediaType.TRACK)
    internal val videos = MediaBookmarkStore(dataSource, BookmarkMediaType.VIDEO)
}
