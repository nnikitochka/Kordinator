package su.nnedition.kord.repository.audit

import su.nnedition.kord.audit.AuditEventFilter
import su.nnedition.kord.audit.AuditEventRecord
import su.nnedition.kord.audit.AuditEventStore

/** Текущий журнал и его реестр архивов координируются общей блокировкой. */
interface JournalRepository : AuditEventStore {
    val archives: ArchiveRegistryRepository

    /** Чтение согласованного снимка журнала и реестра архивов. */
    fun <T> snapshot(block: () -> T): T

    /** Исключительная публикация архива относительно чтения и записи журнала. */
    fun <T> publish(block: () -> T): T

    fun candidates(filter: AuditEventFilter, maxRows: Int): List<AuditEventRecord>
}
