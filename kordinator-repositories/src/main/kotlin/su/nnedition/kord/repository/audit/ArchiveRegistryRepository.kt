package su.nnedition.kord.repository.audit

import java.time.Instant
import su.nnedition.kord.audit.AuditEventRecord
import su.nnedition.kord.audit.EventJournalArchiveEntry
import su.nnedition.kord.audit.StoredArchiveSettings

interface ArchiveRegistryRepository {
    fun settings(): StoredArchiveSettings?
    fun saveSettings(path: String, hotDays: Int): StoredArchiveSettings?
    fun saveRun(at: Instant, result: String, message: String)
    fun entries(): List<EventJournalArchiveEntry>
    fun earliestBefore(cutoff: Instant): Instant?
    fun events(from: Instant, to: Instant): List<AuditEventRecord>

    /** В одной транзакции регистрирует проверенный архив и удаляет именно экспортированные строки. */
    fun register(entry: EventJournalArchiveEntry, rows: List<AuditEventRecord>)
}
