package su.nnedition.kord.repository.listening

import java.util.UUID
import su.nnedition.kord.domain.listening.ListeningIntervalHistory
import su.nnedition.kord.domain.listening.ListeningSessionRow

interface ListeningRepository {
    /** Атомарная операция; при ошибке SQL реализация может повторить весь блок. */
    fun <T> write(block: ListeningWriteScope.() -> T): T

    fun recent(userId: Long, limit: Int): List<ListeningSessionRow>
    fun intervals(userId: Long, sessionId: UUID): List<ListeningIntervalHistory>
    fun completedListens(userId: Long, sessionId: UUID): Long
    fun popularTrackCounts(distinctIds: List<Long>, safeLimit: Int): List<Pair<Long, Long>>
}
