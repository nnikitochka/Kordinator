package su.nnedition.kord.dao.bookmark

import javax.sql.DataSource

/** Общий слой хранения JDBC для пользовательских позиций возобновления воспроизведения. */
class MediaBookmarkDao(dataSource: DataSource) {
    internal val tracks = MediaBookmarkStore(dataSource, BookmarkMediaType.TRACK)
    internal val videos = MediaBookmarkStore(dataSource, BookmarkMediaType.VIDEO)
}
