package su.nnedition.kord.repository.listening

import java.util.UUID
import su.nnedition.kord.domain.listening.ListeningExistingEvent
import su.nnedition.kord.domain.listening.ListeningIntervalEvent

/** Область записи сеансов и интервалов, действующая только во время вызова write. */
interface ListeningWriteScope {
    fun lockSession(userId: Long, sessionId: UUID): Long?
    fun insertSession(userId: Long, sessionId: UUID, trackId: Long, durationSeconds: Int, playerId: String?)
    fun existingEvent(userId: Long, eventId: UUID): ListeningExistingEvent?
    fun insertInterval(userId: Long, event: ListeningIntervalEvent)
    fun visitIntervals(userId: Long, sessionId: UUID, visit: (Long, Long) -> Unit)
    fun updateCount(userId: Long, sessionId: UUID, durationSeconds: Int, completed: Long)
}
