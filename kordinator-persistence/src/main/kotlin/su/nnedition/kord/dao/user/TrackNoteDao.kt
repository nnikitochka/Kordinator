package su.nnedition.kord.dao.user

import java.sql.Timestamp
import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.domain.user.TrackNote
import su.nnedition.kord.repository.user.TrackNoteRepository

class TrackNoteDao(private val dataSource: DataSource) : TrackNoteRepository {
    override fun get(userId: Long, trackId: Long): TrackNote? = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT note, created_at, updated_at FROM user_track_note WHERE user_id = ? AND track_id = ?",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setLong(2, trackId)
            statement.executeQuery().use { rows ->
                if (rows.next()) {
                    TrackNote(
                        trackId,
                        rows.getString("note"),
                        rows.getTimestamp("created_at").toInstant(),
                        rows.getTimestamp("updated_at").toInstant(),
                    )
                } else {
                    null
                }
            }
        }
    }

    override fun save(userId: Long, trackId: Long, normalized: String): Boolean {
        val now = Timestamp.from(Instant.now())
        return dataSource.connection.use { connection ->
            val updated = connection.prepareStatement(
                "UPDATE user_track_note SET note = ?, updated_at = ? WHERE user_id = ? AND track_id = ?",
            ).use { statement ->
                statement.setString(1, normalized)
                statement.setTimestamp(2, now)
                statement.setLong(3, userId)
                statement.setLong(4, trackId)
                statement.executeUpdate()
            }
            if (updated == 0) {
                connection.prepareStatement(
                    "INSERT INTO user_track_note (user_id, track_id, note, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
                ).use { statement ->
                    statement.setLong(1, userId)
                    statement.setLong(2, trackId)
                    statement.setString(3, normalized)
                    statement.setTimestamp(4, now)
                    statement.setTimestamp(5, now)
                    statement.executeUpdate()
                }
            }
            true
        }
    }

    override fun delete(userId: Long, trackId: Long): Boolean {
        return dataSource.connection.use { connection ->
            connection.prepareStatement("DELETE FROM user_track_note WHERE user_id = ? AND track_id = ?").use { statement ->
                statement.setLong(1, userId)
                statement.setLong(2, trackId)
                statement.executeUpdate() > 0
            }
        }
    }
}
