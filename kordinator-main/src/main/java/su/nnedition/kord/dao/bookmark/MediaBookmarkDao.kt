package su.nnedition.kord.dao.bookmark

import java.sql.Timestamp
import java.time.Instant
import javax.sql.DataSource

internal enum class BookmarkMediaType(val table: String, val mediaIdColumn: String) {
    TRACK("track_bookmark", "track_id"),
    VIDEO("video_bookmark", "video_id"),
}

internal data class StoredBookmark(
    val mediaId: Long,
    val positionMillis: Long,
    val comment: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)

/** Shared JDBC persistence for per-user media resume positions. */
class MediaBookmarkDao(dataSource: DataSource) {
    internal val tracks = MediaBookmarkStore(dataSource, BookmarkMediaType.TRACK)
    internal val videos = MediaBookmarkStore(dataSource, BookmarkMediaType.VIDEO)
}

internal class MediaBookmarkStore(
    private val dataSource: DataSource,
    private val mediaType: BookmarkMediaType,
) {
    fun list(userId: Long): List<StoredBookmark> = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT ${mediaType.mediaIdColumn}, position_ms, comment, created_at, updated_at " +
                "FROM ${mediaType.table} WHERE user_id = ? ORDER BY updated_at DESC, ${mediaType.mediaIdColumn}",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { result ->
                buildList {
                    while (result.next()) {
                        add(
                            StoredBookmark(
                                result.getLong(mediaType.mediaIdColumn),
                                result.getLong("position_ms"),
                                result.getString("comment"),
                                result.getTimestamp("created_at").toInstant(),
                                result.getTimestamp("updated_at").toInstant(),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun save(userId: Long, mediaId: Long, positionMillis: Long, comment: String?) {
        val now = Timestamp.from(Instant.now())
        dataSource.connection.use { connection ->
            val updated = connection.prepareStatement(
                "UPDATE ${mediaType.table} SET position_ms = ?, comment = ?, updated_at = ? " +
                    "WHERE user_id = ? AND ${mediaType.mediaIdColumn} = ?",
            ).use { statement ->
                statement.setLong(1, positionMillis)
                statement.setString(2, comment)
                statement.setTimestamp(3, now)
                statement.setLong(4, userId)
                statement.setLong(5, mediaId)
                statement.executeUpdate()
            }
            if (updated == 0) {
                connection.prepareStatement(
                    "INSERT INTO ${mediaType.table} (user_id, ${mediaType.mediaIdColumn}, position_ms, comment, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?)",
                ).use { statement ->
                    statement.setLong(1, userId)
                    statement.setLong(2, mediaId)
                    statement.setLong(3, positionMillis)
                    statement.setString(4, comment)
                    statement.setTimestamp(5, now)
                    statement.setTimestamp(6, now)
                    statement.executeUpdate()
                }
            }
        }
    }

    fun delete(userId: Long, mediaId: Long): Boolean = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "DELETE FROM ${mediaType.table} WHERE user_id = ? AND ${mediaType.mediaIdColumn} = ?",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setLong(2, mediaId)
            statement.executeUpdate() > 0
        }
    }
}
