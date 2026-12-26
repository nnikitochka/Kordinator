package su.nnedition.kord.dao.audit

import java.sql.Connection
import java.sql.Timestamp
import java.util.concurrent.locks.ReentrantReadWriteLock
import javax.sql.DataSource
import kotlin.concurrent.read
import kotlin.concurrent.write
import org.slf4j.LoggerFactory
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.audit.AuditEventFilter
import su.nnedition.kord.audit.AuditEventPage
import su.nnedition.kord.audit.AuditEventRecord
import su.nnedition.kord.repository.audit.ArchiveRegistryRepository
import su.nnedition.kord.repository.audit.JournalRepository

class AuditEventDao(private val source: DataSource) : JournalRepository, TransactionalAuditRecorder {
    override val archives: ArchiveRegistryRepository = ArchiveRegistryDao(source)
    private val lock = ReentrantReadWriteLock(true)

    // Чтение и запись журнала используют общую блокировку с публикацией месячных архивов.
    override fun <T> snapshot(block: () -> T): T = lock.read(block)
    override fun <T> publish(block: () -> T): T = lock.write(block)

    override fun record(event: AuditEvent) {
        try {
            snapshot { source.connection.use { insert(it, event) } }
        } catch (failure: Exception) {
            // Отдельные события записываются по возможности. При транзакционной записи ошибка передаётся вызывающему коду.
            logger.warn("Could not append event journal entry", failure)
        }
    }

    override fun record(connection: Connection, event: AuditEvent) {
        snapshot { insert(connection, event) }
    }

    private fun insert(connection: Connection, event: AuditEvent) {
        connection.prepareStatement(INSERT_SQL).use { statement ->
            statement.setTimestamp(1, Timestamp.from(event.occurredAt))
            statement.setString(2, event.category.take(128))
            statement.setString(3, event.action.take(128))
            statement.setString(4, event.initiatorType.name)
            statement.setString(5, event.initiatorId?.take(255))
            statement.setString(6, event.initiatorName?.take(512))
            statement.setString(7, event.targetType?.take(128))
            statement.setString(8, event.targetId?.take(255))
            statement.setString(9, event.targetName?.take(512))
            statement.setString(10, event.result.name)
            statement.setString(11, event.summary?.take(2000))
            statement.setString(12, encodeDetails(event.details))
            statement.setString(13, event.operationId?.take(255))
            statement.executeUpdate()
        }
    }

    override fun list(filter: AuditEventFilter): AuditEventPage = snapshot {
        val limit = filter.limit.coerceIn(1, 200)
        AuditEventPage.fromOrdered(candidates(filter, limit + 1), limit)
    }

    override fun candidates(filter: AuditEventFilter, maxRows: Int): List<AuditEventRecord> =
        source.connection.use { it.queryEvents(filter, maxRows, Timestamp::from) }

    private companion object {
        val logger = LoggerFactory.getLogger(AuditEventDao::class.java)
        const val INSERT_SQL = """INSERT INTO event_journal (
            occurred_at, category, action, initiator_type, initiator_id, initiator_name, target_type,
            target_id, target_name, result, summary, details_json, operation_id
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"""
    }
}
