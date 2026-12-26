package su.nnedition.kord.repository.audit

import java.nio.file.Path
import su.nnedition.kord.audit.AuditEventFilter
import su.nnedition.kord.audit.AuditEventRecord

/** Хранилище отдельных файлов архивов журнала. */
interface JournalArchiveRepository {
    fun query(path: Path, filter: AuditEventFilter, maxRows: Int): List<AuditEventRecord>
    fun write(path: Path, rows: List<AuditEventRecord>)
    fun verify(path: Path, expected: List<AuditEventRecord>)
}
