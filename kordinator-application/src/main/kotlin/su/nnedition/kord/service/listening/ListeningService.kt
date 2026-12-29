package su.nnedition.kord.service.listening

import java.util.UUID
import su.nnedition.kord.repository.listening.ListeningRepository
import su.nnedition.kord.repository.listening.ListeningWriteScope
import su.nnedition.kord.domain.listening.ListeningIntervalEvent
import su.nnedition.kord.domain.listening.ListeningSessionHistory
import su.nnedition.kord.service.MediaCatalogService

/** Долговечный идемпотентный журнал интервалов для измерения повторных прослушиваний. */
class ListeningService(
    private val sessions: ListeningRepository,
    private val mediaCatalog: MediaCatalogService,
) {
    fun openSession(userId: Long, sessionId: UUID, trackId: Long, accessibleLibraryIds: Set<Long>?, playerId: String? = null): Boolean {
        val track = mediaCatalog.track(trackId, accessibleLibraryIds) ?: return false
        sessions.write {
            ensureSession(userId, sessionId, trackId, track.durationSeconds, playerId)
            recompute(userId, sessionId, track.durationSeconds)
        }
        return true
    }

    /** Атомарно сохраняет весь пакет. Дубли событий с одинаковыми ID и данными подтверждаются. */
    fun record(userId: Long, events: List<ListeningIntervalEvent>, accessibleLibraryIds: Set<Long>?, playerId: String? = null): List<UUID>? {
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
        return sessions.write {
            sessionTracks.forEach { (sessionId, trackId) ->
                ensureSession(userId, sessionId, trackId, tracks.getValue(trackId).durationSeconds, playerId)
            }
            events.forEach { event ->
                val old = existingEvent(userId, event.eventId)
                if (old != null) {
                    if (old.sessionId != event.sessionId.toString() || old.trackId != event.trackId ||
                        old.startMs != event.startMs || old.endMs != event.endMs
                    ) throw ListeningConflict("Event ID was already used for a different interval")
                } else {
                    insertInterval(userId, event)
                }
            }
            sessionTracks.forEach { (sessionId, trackId) ->
                recompute(userId, sessionId, tracks.getValue(trackId).durationSeconds)
            }
            events.map { it.eventId }
        }
    }

    fun history(userId: Long, accessibleLibraryIds: Set<Long>?, limit: Int): List<ListeningSessionHistory> {
        val recent = sessions.recent(userId, limit.coerceIn(1, MAX_HISTORY_LIMIT))
        return recent.mapNotNull { session ->
            val track = mediaCatalog.track(session.trackId, accessibleLibraryIds) ?: return@mapNotNull null
            val currentSession = if (track.durationSeconds > 0) {
                sessions.write {
                    ensureSession(userId, session.sessionId, session.trackId, track.durationSeconds)
                    recompute(userId, session.sessionId, track.durationSeconds)
                }
                session.copy(
                    completedListens = sessions.completedListens(userId, session.sessionId),
                    verifiedDurationSeconds = track.durationSeconds,
                )
            } else {
                session
            }
            val intervals = sessions.intervals(userId, session.sessionId)
            val coverage = ListeningCoverage(currentSession.verifiedDurationSeconds?.toLong()?.times(1000L))
            intervals.forEach { coverage.add(it.startMs, it.endMs) }
            val (uniqueCoveredMs, totalCoveredMs) = coverage.totals()
            ListeningSessionHistory(
                currentSession.sessionId, currentSession.trackId, currentSession.startedAt, currentSession.verifiedDurationSeconds,
                currentSession.completedListens, uniqueCoveredMs, totalCoveredMs, intervals, currentSession.playerId,
            )
        }
    }

    /** Суммарное за всё время количество завершённых прослушиваний, ограниченное вызывающим кодом разрешёнными ID треков исполнителя. */
    fun popularTrackCounts(trackIds: List<Long>, limit: Int): Map<Long, Long> {
        if (trackIds.isEmpty()) return emptyMap()
        val distinctIds = trackIds.distinct()
        val safeLimit = limit.coerceIn(1, MAX_POPULAR_LIMIT)
        val counts = sessions.popularTrackCounts(distinctIds, safeLimit)
        return counts.sortedWith(compareByDescending<Pair<Long, Long>> { it.second }.thenBy { it.first })
            .take(safeLimit).toMap()
    }

    private fun ListeningWriteScope.ensureSession(userId: Long, sessionId: UUID, trackId: Long, durationSeconds: Int, playerId: String? = null) {
        val existingTrack = lockSession(userId, sessionId)
        if (existingTrack != null) {
            if (existingTrack != trackId) throw ListeningConflict("Session ID is already associated with another track")
            return
        }
        insertSession(userId, sessionId, trackId, durationSeconds, playerId)
    }

    private fun ListeningWriteScope.recompute(userId: Long, sessionId: UUID, durationSeconds: Int) {
        if (durationSeconds <= 0) return
        val coverage = ListeningCoverage(durationSeconds.toLong() * 1000L)
        visitIntervals(userId, sessionId, coverage::add)
        updateCount(userId, sessionId, durationSeconds, coverage.completedListens())
    }

    private companion object {
        const val MAX_BATCH_SIZE = 500
        const val MAX_HISTORY_LIMIT = 100
        const val MAX_POPULAR_LIMIT = 100
    }
}
