package su.nnedition.kord.audit

import java.nio.file.Path
import su.nnedition.kord.repository.audit.JournalRepository
import su.nnedition.kord.repository.audit.JournalArchiveRepository

/** Объединяет отсортированные страницы текущего журнала и его месячных архивов с помощью одного курсора. */
internal class EventJournalReader(private val journal: JournalRepository, private val archiveFiles: JournalArchiveRepository) {
    private val newestFirst = compareByDescending<AuditEventRecord> { it.event.occurredAt }.thenByDescending { it.id }

    fun list(filter: AuditEventFilter): AuditEventPage = journal.snapshot {
        val limit = filter.limit.coerceIn(1, 200)
        val unavailable = mutableListOf<UnavailableArchiveRange>()
        val candidates = mutableListOf<AuditEventRecord>()
        val from = filter.from
        val to = filter.to
        for (archive in journal.archives.entries()) {
            if (from != null && from >= archive.to) continue
            if (to != null && to < archive.from) continue
            try {
                candidates += archiveFiles.query(Path.of(archive.path), filter, limit + 1)
            } catch (_: Exception) {
                unavailable += UnavailableArchiveRange(archive.from.toString(), archive.to.toString())
            }
            if (candidates.size > 2 * (limit + 1)) {
                val top = candidates.distinctBy { it.id }.sortedWith(newestFirst).take(limit + 1)
                candidates.clear()
                candidates += top
            }
        }
        candidates += journal.candidates(filter, limit + 1)
        val ordered = candidates.distinctBy { it.id }.sortedWith(newestFirst)
        AuditEventPage.fromOrdered(ordered, limit, unavailable)
    }
}
