package su.nnedition.kord.dao.playback

import java.sql.Timestamp
import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.dao.writeTransaction
import su.nnedition.kord.domain.playback.SavedPlayQueue
import su.nnedition.kord.repository.playback.SavedPlayQueueRepository

class SavedPlayQueueDao(private val dataSource: DataSource) : SavedPlayQueueRepository {
    override fun get(userId: Long): SavedPlayQueue = dataSource.connection.use { connection ->
        val queue = connection.prepareStatement(
            "SELECT current_track_id, position_ms, updated_at FROM user_play_queue WHERE user_id = ?",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows ->
                if (!rows.next()) null else {
                    val currentTrackId = rows.getLong("current_track_id").let { if (rows.wasNull()) null else it }
                    Triple(currentTrackId, rows.getLong("position_ms"), rows.getTimestamp("updated_at").toInstant())
                }
            }
        }
        val trackIds = if (queue == null) emptyList() else connection.prepareStatement(
            "SELECT track_id FROM user_play_queue_track WHERE user_id = ? ORDER BY position",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getLong(1)) } }
        }
        SavedPlayQueue(trackIds, queue?.first, queue?.second ?: 0L, queue?.third)
    }

    override fun save(
        userId: Long,
        trackIds: List<Long>,
        currentTrackId: Long?,
        positionMillis: Long,
    ): SavedPlayQueue {
        val now = Instant.now()
        dataSource.writeTransaction { connection ->
            val exists = connection.prepareStatement("SELECT 1 FROM user_play_queue WHERE user_id = ?").use { statement ->
                statement.setLong(1, userId)
                statement.executeQuery().use { it.next() }
            }
            if (exists) {
                connection.prepareStatement(
                    "UPDATE user_play_queue SET current_track_id = ?, position_ms = ?, updated_at = ? WHERE user_id = ?",
                ).use { statement ->
                    statement.setObject(1, currentTrackId)
                    statement.setLong(2, positionMillis)
                    statement.setTimestamp(3, Timestamp.from(now))
                    statement.setLong(4, userId)
                    check(statement.executeUpdate() == 1) { "Queue disappeared during update" }
                }
            } else {
                connection.prepareStatement(
                    "INSERT INTO user_play_queue (user_id, current_track_id, position_ms, updated_at) VALUES (?, ?, ?, ?)",
                ).use { statement ->
                    statement.setLong(1, userId)
                    statement.setObject(2, currentTrackId)
                    statement.setLong(3, positionMillis)
                    statement.setTimestamp(4, Timestamp.from(now))
                    statement.executeUpdate()
                }
            }
            connection.prepareStatement("DELETE FROM user_play_queue_track WHERE user_id = ?").use { statement ->
                statement.setLong(1, userId)
                statement.executeUpdate()
            }
            connection.prepareStatement(
                "INSERT INTO user_play_queue_track (user_id, position, track_id) VALUES (?, ?, ?)",
            ).use { statement ->
                trackIds.forEachIndexed { position, trackId ->
                    statement.setLong(1, userId)
                    statement.setInt(2, position)
                    statement.setLong(3, trackId)
                    statement.addBatch()
                }
                if (trackIds.isNotEmpty()) statement.executeBatch()
            }
        }
        return SavedPlayQueue(trackIds, currentTrackId, positionMillis, now)
    }

    override fun clear(userId: Long) {
        dataSource.connection.use { connection ->
            connection.prepareStatement("DELETE FROM user_play_queue WHERE user_id = ?").use { statement ->
                statement.setLong(1, userId)
                statement.executeUpdate()
            }
        }
    }
}
