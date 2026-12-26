package su.nnedition.kord.dao.listening

import java.sql.SQLException
import java.util.UUID
import javax.sql.DataSource
import su.nnedition.kord.dao.writeTransaction
import su.nnedition.kord.domain.listening.ListeningIntervalHistory

class ListeningDao(private val dataSource: DataSource) {
    internal fun <T> write(block: ListeningWriter.() -> T): T {
        repeat(2) {
            try {
                return dataSource.writeTransaction { ListeningWriter(it).block() }
            } catch (_: SQLException) {
                // Retry the entire batch on a fresh connection, including all session locks.
            }
        }
        return dataSource.writeTransaction { ListeningWriter(it).block() }
    }

    internal fun recent(userId: Long, limit: Int): List<ListeningSessionRow> =
        dataSource.connection.use { connection ->
            connection.prepareStatement(
                "SELECT session_id, track_id, created_at, verified_duration_seconds, completed_listens " +
                    "FROM listening_session WHERE user_id = ? ORDER BY created_at DESC, session_id DESC LIMIT ?",
            ).use { statement ->
                statement.setLong(1, userId)
                statement.setInt(2, limit)
                statement.executeQuery().use { rows ->
                    buildList {
                        while (rows.next()) {
                            add(
                                ListeningSessionRow(
                                    UUID.fromString(rows.getString("session_id")), rows.getLong("track_id"),
                                    rows.getTimestamp("created_at").toInstant(),
                                    rows.getObject("verified_duration_seconds")?.let { rows.getInt("verified_duration_seconds") },
                                    rows.getLong("completed_listens"),
                                ),
                            )
                        }
                    }
                }
            }
        }

    fun intervals(userId: Long, sessionId: UUID): List<ListeningIntervalHistory> =
        dataSource.connection.use { connection ->
            connection.prepareStatement(
                "SELECT event_id, start_ms, end_ms, created_at FROM listening_interval " +
                    "WHERE user_id = ? AND session_id = ? ORDER BY created_at, event_id",
            ).use { statement ->
                statement.setLong(1, userId)
                statement.setString(2, sessionId.toString())
                statement.executeQuery().use { rows ->
                    buildList {
                        while (rows.next()) {
                            add(
                                ListeningIntervalHistory(
                                    UUID.fromString(rows.getString("event_id")), rows.getLong("start_ms"),
                                    rows.getLong("end_ms"), rows.getTimestamp("created_at").toInstant(),
                                ),
                            )
                        }
                    }
                }
            }
        }

    fun completedListens(userId: Long, sessionId: UUID): Long = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT completed_listens FROM listening_session WHERE user_id = ? AND session_id = ?",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setString(2, sessionId.toString())
            statement.executeQuery().use { rows -> if (rows.next()) rows.getLong(1) else 0L }
        }
    }

    fun popularTrackCounts(distinctIds: List<Long>, safeLimit: Int): List<Pair<Long, Long>> =
        distinctIds.chunked(500).flatMap { idChunk ->
            val placeholders = idChunk.joinToString(",") { "?" }
            dataSource.connection.use { connection ->
                connection.prepareStatement(
                    "SELECT track_id, SUM(completed_listens) AS listens FROM listening_session " +
                        "WHERE track_id IN ($placeholders) GROUP BY track_id HAVING SUM(completed_listens) > 0 " +
                        "ORDER BY listens DESC, track_id LIMIT ?",
                ).use { statement ->
                    idChunk.forEachIndexed { index, id -> statement.setLong(index + 1, id) }
                    statement.setInt(idChunk.size + 1, safeLimit)
                    statement.executeQuery().use { rows ->
                        buildList { while (rows.next()) add(rows.getLong("track_id") to rows.getLong("listens")) }
                    }
                }
            }
        }
}
