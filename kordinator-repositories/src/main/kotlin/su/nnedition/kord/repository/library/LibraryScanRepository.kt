package su.nnedition.kord.repository.library

import java.time.Instant
import su.nnedition.kord.domain.library.LibraryScan

/** Хранит состояние заданий сканирования медиатек. */
interface LibraryScanRepository {
    fun enqueue(id: String, libraryId: Long, now: Instant)
    fun hasActiveJob(libraryId: Long): Boolean
    fun recoverInterruptedScans()
    fun latestScan(libraryId: Long): LibraryScan?
    fun findScan(scanId: String): LibraryScan?
    fun updateProgress(scanId: String, count: Long, errors: Long)
    fun claim(scanId: String): Boolean
    fun finish(scanId: String, state: String, count: Long, errors: Long)
}
