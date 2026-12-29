package su.nnedition.kord.dao.listening

import su.nnedition.kord.dao.AccountWorkScope
import su.nnedition.kord.domain.listening.ListeningExistingEvent
import su.nnedition.kord.repository.listening.ListeningWriteScope
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import su.nnedition.kord.domain.listening.ListeningIntervalEvent

internal class ListeningWriter(private val scope: AccountWorkScope) : ListeningWriteScope {
    private val connection get() = scope.connection
    override fun lockSession(userId: Long, sessionId: UUID): Long? =
        connection.prepareStatement(
            "SELECT track_id FROM listening_session WHERE user_id = ? AND session_id = ? FOR UPDATE",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setString(2, sessionId.toString())
            statement.executeQuery().use { rows -> if (rows.next()) rows.getLong(1) else null }
        }

    override fun insertSession(userId: Long, sessionId: UUID, trackId: Long, durationSeconds: Int, playerId: String?) {
        connection.prepareStatement(
            "INSERT INTO listening_session (user_id, session_id, track_id, created_at, completed_listens, verified_duration_seconds, player_id) VALUES (?, ?, ?, ?, 0, ?, ?)",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setString(2, sessionId.toString())
            statement.setLong(3, trackId)
            statement.setTimestamp(4, Timestamp.from(Instant.now()))
            statement.setObject(5, durationSeconds.takeIf { it > 0 })
            statement.setString(6, playerId)
            statement.executeUpdate()
        }
    }

    override fun existingEvent(userId: Long, eventId: UUID): ListeningExistingEvent? =
        connection.prepareStatement(
            "SELECT session_id, track_id, start_ms, end_ms FROM listening_interval WHERE user_id = ? AND event_id = ?",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setString(2, eventId.toString())
            statement.executeQuery().use { rows ->
                if (rows.next()) ListeningExistingEvent(rows.getString(1), rows.getLong(2), rows.getLong(3), rows.getLong(4)) else null
            }
        }

    override fun insertInterval(userId: Long, event: ListeningIntervalEvent) {
        connection.prepareStatement(
            "INSERT INTO listening_interval (user_id, event_id, session_id, track_id, start_ms, end_ms, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setString(2, event.eventId.toString())
            statement.setString(3, event.sessionId.toString())
            statement.setLong(4, event.trackId)
            statement.setLong(5, event.startMs)
            statement.setLong(6, event.endMs)
            statement.setTimestamp(7, Timestamp.from(Instant.now()))
            statement.executeUpdate()
        }
    }

    override fun visitIntervals(userId: Long, sessionId: UUID, visit: (Long, Long) -> Unit) {
        connection.prepareStatement(
            "SELECT start_ms, end_ms FROM listening_interval WHERE user_id = ? AND session_id = ?",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setString(2, sessionId.toString())
            statement.executeQuery().use { rows ->
                while (rows.next()) visit(rows.getLong(1), rows.getLong(2))
            }
        }
    }

    override fun updateCount(userId: Long, sessionId: UUID, durationSeconds: Int, completed: Long) {
        connection.prepareStatement(
            "UPDATE listening_session SET completed_listens = ?, verified_duration_seconds = ? WHERE user_id = ? AND session_id = ?",
        ).use { statement ->
            statement.setLong(1, completed)
            statement.setInt(2, durationSeconds)
            statement.setLong(3, userId)
            statement.setString(4, sessionId.toString())
            statement.executeUpdate()
        }
    }
}
