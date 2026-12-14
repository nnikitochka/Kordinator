package su.nnedition.kord.service.listening

import su.nnedition.kord.service.KtorCoreMediaCatalogService
import java.sql.Connection
import java.sql.SQLException
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import javax.sql.DataSource

/** Durable, idempotent interval log for measuring repeated listening coverage. */
class ListeningService(
    private val dataSource: DataSource,
    private val mediaCatalog: KtorCoreMediaCatalogService,
) {
    fun openSession(userId: Long, sessionId: UUID, trackId: Long, accessibleLibraryIds: Set<Long>?): Boolean {
        val track = mediaCatalog.track(trackId, accessibleLibraryIds) ?: return false
        transactWithRetry { connection ->
            ensureSession(connection, userId, sessionId, trackId, track.durationSeconds)
            recompute(connection, userId, sessionId, track.durationSeconds)
        }
        return true
    }

    /** Stores a whole batch atomically. Duplicate event IDs with identical data are acknowledged. */
    fun record(userId: Long, events: List<ListeningIntervalEvent>, accessibleLibraryIds: Set<Long>?): List<UUID>? {
        require(events.size <= MAX_BATCH_SIZE) { "At most $MAX_BATCH_SIZE listening intervals may be sent at once" }
        require(events.all { it.trackId >= 0 && it.startMs >= 0 && it.endMs > it.startMs }) {
            "Intervals must have a non-negative track and start, and end after start"
        }
        require(events.map { it.eventId }.distinct().size == events.size) { "Event IDs must be unique within a batch" }
        if (events.isEmpty()) return emptyList()
        val tracks = events.map { it.trackId }.distinct().associateWith { trackId ->
            mediaCatalog.track(trackId, accessibleLibraryIds) ?: return null
        }
        require(events.groupBy { it.sessionId }.values.all { group -> group.map { it.trackId }.distinct().size == 1 }) {
            "A session cannot contain intervals for multiple tracks"
        }
        val sessionTracks = events.map { it.sessionId to it.trackId }.distinct().toMap().toSortedMap()
        val result = transactWithRetry { connection ->
            sessionTracks.forEach { (sessionId, trackId) ->
                ensureSession(connection, userId, sessionId, trackId, tracks.getValue(trackId).durationSeconds)
            }
            events.forEach { event ->
                val old = connection.prepareStatement(
                    "SELECT session_id, track_id, start_ms, end_ms FROM listening_interval WHERE user_id = ? AND event_id = ?",
                ).use { statement ->
                    statement.setLong(1, userId)
                    statement.setString(2, event.eventId.toString())
                    statement.executeQuery().use { rows ->
                        if (rows.next()) ListeningExistingEvent(rows.getString(1), rows.getLong(2), rows.getLong(3), rows.getLong(4)) else null
                    }
                }
                if (old != null) {
                    if (old.sessionId != event.sessionId.toString() || old.trackId != event.trackId ||
                        old.startMs != event.startMs || old.endMs != event.endMs
                    ) throw ListeningConflict("Event ID was already used for a different interval")
                } else {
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
            }
            sessionTracks.forEach { (sessionId, trackId) ->
                recompute(connection, userId, sessionId, tracks.getValue(trackId).durationSeconds)
            }
            events.map { it.eventId }
        }
        return result
    }

    fun history(userId: Long, accessibleLibraryIds: Set<Long>?, limit: Int): List<ListeningSessionHistory> {
        val sessions = dataSource.connection.use { connection ->
            connection.prepareStatement(
                "SELECT session_id, track_id, created_at, verified_duration_seconds, completed_listens " +
                    "FROM listening_session WHERE user_id = ? ORDER BY created_at DESC, session_id DESC LIMIT ?",
            ).use { statement ->
                statement.setLong(1, userId)
                statement.setInt(2, limit.coerceIn(1, MAX_HISTORY_LIMIT))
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
        return sessions.mapNotNull { session ->
            val track = mediaCatalog.track(session.trackId, accessibleLibraryIds) ?: return@mapNotNull null
            val currentSession = if (track.durationSeconds > 0) {
                transactWithRetry { connection ->
                    ensureSession(connection, userId, session.sessionId, session.trackId, track.durationSeconds)
                    recompute(connection, userId, session.sessionId, track.durationSeconds)
                }
                session.copy(
                    completedListens = completedListens(userId, session.sessionId),
                    verifiedDurationSeconds = track.durationSeconds,
                )
            } else {
                session
            }
            val intervals = dataSource.connection.use { connection ->
                connection.prepareStatement(
                    "SELECT event_id, start_ms, end_ms, created_at FROM listening_interval " +
                        "WHERE user_id = ? AND session_id = ? ORDER BY created_at, event_id",
                ).use { statement ->
                    statement.setLong(1, userId)
                    statement.setString(2, session.sessionId.toString())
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
            val endpoints = sortedMapOf<Long, Int>()
            val maxPosition = currentSession.verifiedDurationSeconds?.toLong()?.times(1000L)
            intervals.forEach { interval ->
                val start = maxPosition?.let { interval.startMs.coerceIn(0, it) } ?: interval.startMs.coerceAtLeast(0)
                val end = maxPosition?.let { interval.endMs.coerceIn(0, it) } ?: interval.endMs.coerceAtLeast(0)
                if (end > start) {
                    endpoints[start] = (endpoints[start] ?: 0) + 1
                    endpoints[end] = (endpoints[end] ?: 0) - 1
                }
            }
            var depth = 0
            var previous = 0L
            var uniqueCoveredMs = 0L
            var totalCoveredMs = 0L
            endpoints.forEach { (position, change) ->
                if (position > previous && depth > 0) {
                    uniqueCoveredMs += position - previous
                    totalCoveredMs += (position - previous) * depth
                }
                depth += change
                previous = position
            }
            ListeningSessionHistory(
                currentSession.sessionId, currentSession.trackId, currentSession.startedAt, currentSession.verifiedDurationSeconds,
                currentSession.completedListens, uniqueCoveredMs, totalCoveredMs, intervals,
            )
        }
    }

    /** Aggregated lifetime completed-listen counts, restricted by the caller to authorized artist track IDs. */
    fun popularTrackCounts(trackIds: List<Long>, limit: Int): Map<Long, Long> {
        if (trackIds.isEmpty()) return emptyMap()
        val distinctIds = trackIds.distinct()
        val safeLimit = limit.coerceIn(1, MAX_POPULAR_LIMIT)
        val counts = distinctIds.chunked(500).flatMap { idChunk ->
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
        return counts.sortedWith(compareByDescending<Pair<Long, Long>> { it.second }.thenBy { it.first })
            .take(safeLimit).toMap()
    }

    private fun ensureSession(connection: Connection, userId: Long, sessionId: UUID, trackId: Long, durationSeconds: Int) {
        val existingTrack = connection.prepareStatement(
            "SELECT track_id FROM listening_session WHERE user_id = ? AND session_id = ? FOR UPDATE",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setString(2, sessionId.toString())
            statement.executeQuery().use { rows -> if (rows.next()) rows.getLong(1) else null }
        }
        if (existingTrack != null) {
            if (existingTrack != trackId) throw ListeningConflict("Session ID is already associated with another track")
            return
        }
        connection.prepareStatement(
            "INSERT INTO listening_session (user_id, session_id, track_id, created_at, completed_listens, verified_duration_seconds) VALUES (?, ?, ?, ?, 0, ?)",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setString(2, sessionId.toString())
            statement.setLong(3, trackId)
            statement.setTimestamp(4, Timestamp.from(Instant.now()))
            statement.setObject(5, durationSeconds.takeIf { it > 0 })
            statement.executeUpdate()
        }
    }

    private fun completedListens(userId: Long, sessionId: UUID): Long = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT completed_listens FROM listening_session WHERE user_id = ? AND session_id = ?",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setString(2, sessionId.toString())
            statement.executeQuery().use { rows -> if (rows.next()) rows.getLong(1) else 0L }
        }
    }

    /** Counts every coverage layer that reaches 80%; intervals remain the source of truth for later duration discovery. */
    private fun recompute(connection: Connection, userId: Long, sessionId: UUID, durationSeconds: Int) {
        if (durationSeconds <= 0) return
        val durationMs = durationSeconds.toLong() * 1000L
        val events = connection.prepareStatement(
            "SELECT start_ms, end_ms FROM listening_interval WHERE user_id = ? AND session_id = ?",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setString(2, sessionId.toString())
            statement.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getLong(1) to rows.getLong(2)) } }
        }
        val boundaries = sortedMapOf<Long, Int>()
        events.forEach { (rawStart, rawEnd) ->
            val start = rawStart.coerceIn(0, durationMs)
            val end = rawEnd.coerceIn(0, durationMs)
            if (end > start) {
                boundaries[start] = (boundaries[start] ?: 0) + 1
                boundaries[end] = (boundaries[end] ?: 0) - 1
            }
        }
        val layerCoverage = mutableListOf<Long>()
        var depth = 0
        var previous = 0L
        boundaries.forEach { (position, change) ->
            if (position > previous && depth > 0) {
                while (layerCoverage.size < depth) layerCoverage += 0L
                for (layer in 0 until depth) layerCoverage[layer] += position - previous
            }
            depth += change
            previous = position
        }
        val minimumCoverage = (durationMs * 4 + 4) / 5
        val completed = layerCoverage.count { it >= minimumCoverage }.toLong()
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

    private fun <T> transactWithRetry(block: (Connection) -> T): T {
        var lastFailure: SQLException? = null
        repeat(3) { attempt ->
            try {
                return dataSource.connection.use { connection ->
                    val oldAutoCommit = connection.autoCommit
                    connection.autoCommit = false
                    try {
                        val result = block(connection)
                        connection.commit()
                        result
                    } catch (failure: Throwable) {
                        connection.rollback()
                        throw failure
                    } finally {
                        connection.autoCommit = oldAutoCommit
                    }
                }
            } catch (failure: SQLException) {
                lastFailure = failure
                if (attempt == 2) throw failure
            }
        }
        throw lastFailure ?: IllegalStateException("Listening transaction did not run")
    }

    private companion object {
        const val MAX_BATCH_SIZE = 500
        const val MAX_HISTORY_LIMIT = 100
        const val MAX_POPULAR_LIMIT = 100
    }
}
