package su.nnedition.kord.dao.audit

import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import su.nnedition.kord.audit.AuditEventFilter
import su.nnedition.kord.audit.AuditEventRecord
import su.nnedition.kord.dao.writeTransaction
import su.nnedition.kord.serialization.KordinatorJson
import su.nnedition.kord.repository.audit.JournalArchiveRepository

object SqliteJournalArchive : JournalArchiveRepository {
    private val format = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSSSSSSS'Z'").withZone(ZoneOffset.UTC)

    private fun timestamp(at: Instant): String = format.format(at)

    private fun openReadOnly(path: Path): Connection {
        Class.forName("org.sqlite.JDBC")
        return DriverManager.getConnection("jdbc:sqlite:${path.toUri()}?mode=ro")
    }

    override fun query(path: Path, filter: AuditEventFilter, maxRows: Int): List<AuditEventRecord> =
        openReadOnly(path).use { it.queryEvents(filter, maxRows, ::timestamp) }

    override fun write(path: Path, rows: List<AuditEventRecord>) {
        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.writeTransaction {
                createSchema(connection)
                connection.prepareStatement("INSERT INTO event_journal VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)").use { statement ->
                    rows.forEach { row ->
                        statement.bind(row)
                        statement.addBatch()
                    }
                    statement.executeBatch()
                }
            }
        }
    }

    private fun createSchema(connection: Connection) {
        connection.createStatement().use { statement ->
            statement.execute(
                """CREATE TABLE event_journal (
                    id INTEGER PRIMARY KEY, occurred_at TEXT NOT NULL, category TEXT NOT NULL, action TEXT NOT NULL,
                    initiator_type TEXT NOT NULL, initiator_id TEXT, initiator_name TEXT, target_type TEXT,
                    target_id TEXT, target_name TEXT, result TEXT NOT NULL, summary TEXT,
                    details_json TEXT NOT NULL, operation_id TEXT
                )""",
            )
            statement.execute("CREATE INDEX event_journal_time_id ON event_journal (occurred_at DESC, id DESC)")
            statement.execute("CREATE INDEX event_journal_category_time ON event_journal (category, occurred_at DESC)")
        }
    }

    private fun PreparedStatement.bind(row: AuditEventRecord) {
        val event = row.event
        setLong(1, row.id)
        setString(2, timestamp(event.occurredAt))
        setString(3, event.category)
        setString(4, event.action)
        setString(5, event.initiatorType.name)
        setString(6, event.initiatorId)
        setString(7, event.initiatorName)
        setString(8, event.targetType)
        setString(9, event.targetId)
        setString(10, event.targetName)
        setString(11, event.result.name)
        setString(12, event.summary)
        setString(13, KordinatorJson.storage.encodeToString(event.details))
        setString(14, event.operationId)
    }

    override fun verify(path: Path, expected: List<AuditEventRecord>) {
        openReadOnly(path).use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT * FROM event_journal ORDER BY id").use { rows ->
                    expected.forEach { record -> check(rows.next() && rows.eventRecord() == record) }
                    check(!rows.next())
                }
            }
        }
    }
}
