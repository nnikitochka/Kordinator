package su.nnedition.kord.dao.audit

import java.sql.Connection
import java.sql.Timestamp
import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.audit.AuditEventRecord
import su.nnedition.kord.audit.EventJournalArchiveEntry
import su.nnedition.kord.dao.writeTransaction
import su.nnedition.kord.audit.StoredArchiveSettings
import su.nnedition.kord.repository.audit.ArchiveRegistryRepository

internal class ArchiveRegistryDao(private val source: DataSource) : ArchiveRegistryRepository {
    override fun settings(): StoredArchiveSettings? = source.connection.use { it.readSettings() }

    private fun Connection.readSettings(): StoredArchiveSettings? = prepareStatement(
        """SELECT archive_path, hot_days, last_run_at, last_run_result, last_run_message
           FROM event_journal_archive_settings WHERE id = 1""",
    ).use { statement ->
        statement.executeQuery().use { rows ->
            if (!rows.next()) return null
            StoredArchiveSettings(rows.getString(1), rows.getInt(2), rows.getTimestamp(3)?.toInstant(), rows.getString(4), rows.getString(5))
        }
    }

    override fun saveSettings(path: String, hotDays: Int): StoredArchiveSettings? = source.writeTransaction { connection ->
        val previous = connection.readSettings()
        val sql = if (previous == null) {
            "INSERT INTO event_journal_archive_settings (archive_path, hot_days, id) VALUES (?, ?, 1)"
        } else {
            "UPDATE event_journal_archive_settings SET archive_path = ?, hot_days = ? WHERE id = 1"
        }
        connection.prepareStatement(sql).use { statement ->
            statement.setString(1, path)
            statement.setInt(2, hotDays)
            statement.executeUpdate()
        }
        previous
    }

    override fun saveRun(at: Instant, result: String, message: String) {
        source.connection.use { connection ->
            connection.prepareStatement(
                """UPDATE event_journal_archive_settings
                   SET last_run_at = ?, last_run_result = ?, last_run_message = ? WHERE id = 1""",
            ).use { statement ->
                statement.setTimestamp(1, Timestamp.from(at))
                statement.setString(2, result)
                statement.setString(3, message.take(240))
                statement.executeUpdate()
            }
        }
    }

    override fun entries(): List<EventJournalArchiveEntry> = source.connection.use { connection ->
        connection.prepareStatement(
            "SELECT archive_path, from_at, to_at FROM event_journal_archive_registry ORDER BY from_at",
        ).use { statement ->
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) {
                        add(EventJournalArchiveEntry(rows.getString(1), rows.getTimestamp(2).toInstant(), rows.getTimestamp(3).toInstant()))
                    }
                }
            }
        }
    }

    override fun earliestBefore(cutoff: Instant): Instant? = source.connection.use { connection ->
        connection.prepareStatement("SELECT MIN(occurred_at) FROM event_journal WHERE occurred_at < ?").use { statement ->
            statement.setTimestamp(1, Timestamp.from(cutoff))
            statement.executeQuery().use { rows -> if (rows.next()) rows.getTimestamp(1)?.toInstant() else null }
        }
    }

    override fun events(from: Instant, to: Instant): List<AuditEventRecord> = source.connection.use { connection ->
        connection.prepareStatement(
            "SELECT * FROM event_journal WHERE occurred_at >= ? AND occurred_at < ? ORDER BY id",
        ).use { statement ->
            statement.setTimestamp(1, Timestamp.from(from))
            statement.setTimestamp(2, Timestamp.from(to))
            statement.executeQuery().use { it.records() }
        }
    }

    /** Регистрирует проверенный файл и удаляет именно экспортированные строки в одной транзакции. */
    override fun register(entry: EventJournalArchiveEntry, rows: List<AuditEventRecord>) {
        source.writeTransaction { connection ->
            connection.prepareStatement(
                "INSERT INTO event_journal_archive_registry (archive_path, from_at, to_at, row_count) VALUES (?, ?, ?, ?)",
            ).use { statement ->
                statement.setString(1, entry.path)
                statement.setTimestamp(2, Timestamp.from(entry.from))
                statement.setTimestamp(3, Timestamp.from(entry.to))
                statement.setInt(4, rows.size)
                statement.executeUpdate()
            }
            rows.chunked(500).forEach { batch ->
                val marks = batch.joinToString(",") { "?" }
                connection.prepareStatement("DELETE FROM event_journal WHERE id IN ($marks)").use { statement ->
                    batch.forEachIndexed { index, row -> statement.setLong(index + 1, row.id) }
                    check(statement.executeUpdate() == batch.size) { "Exported journal rows changed before registration" }
                }
            }
        }
    }
}
