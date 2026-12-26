package su.nnedition.kord.dao.library

import java.sql.Connection
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.domain.library.LibraryScan
import su.nnedition.kord.repository.library.LibraryScanRepository

class LibraryScanDao(private val dataSource: DataSource) : LibraryScanRepository {
    override fun enqueue(id: String, libraryId: Long, now: Instant) {
        dataSource.connection.use { connection ->
            require(!connection.hasActiveJob(libraryId)) { "Library scan is already running" }
            connection.prepareStatement(
                "INSERT INTO library_scan_job (id, library_id, state, tracks_scanned, error_count, started_at) " +
                    "VALUES (?, ?, 'QUEUED', 0, 0, ?)",
            ).use { statement ->
                statement.setString(1, id)
                statement.setLong(2, libraryId)
                statement.setTimestamp(3, Timestamp.from(now))
                statement.executeUpdate()
            }
        }
    }

    override fun hasActiveJob(libraryId: Long): Boolean = dataSource.connection.use { it.hasActiveJob(libraryId) }

    private fun Connection.hasActiveJob(libraryId: Long): Boolean = prepareStatement(
        "SELECT 1 FROM library_scan_job WHERE library_id = ? AND state IN ('QUEUED', 'RUNNING')",
    ).use { statement ->
        statement.setLong(1, libraryId)
        statement.executeQuery().use { it.next() }
    }

    override fun recoverInterruptedScans() {
        dataSource.connection.use { connection ->
            connection.prepareStatement(
                "UPDATE library_scan_job SET state = 'FAILED', error_count = error_count + 1, finished_at = ? " +
                    "WHERE state IN ('QUEUED', 'RUNNING')",
            ).use { statement ->
                statement.setTimestamp(1, Timestamp.from(Instant.now()))
                statement.executeUpdate()
            }
        }
    }

    override fun latestScan(libraryId: Long): LibraryScan? = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT id, library_id, state, tracks_scanned, error_count, started_at, finished_at " +
                "FROM library_scan_job WHERE library_id = ? ORDER BY started_at DESC",
        ).use { statement ->
            statement.setLong(1, libraryId)
            statement.executeQuery().use { rows -> if (rows.next()) rows.toScan() else null }
        }
    }

    override fun findScan(scanId: String): LibraryScan? = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT id, library_id, state, tracks_scanned, error_count, started_at, finished_at " +
                "FROM library_scan_job WHERE id = ?",
        ).use { statement ->
            statement.setString(1, scanId)
            statement.executeQuery().use { rows -> if (rows.next()) rows.toScan() else null }
        }
    }

    override fun updateProgress(scanId: String, count: Long, errors: Long) {
        dataSource.connection.use { connection ->
            connection.prepareStatement(
                "UPDATE library_scan_job SET tracks_scanned = ?, error_count = ? WHERE id = ?",
            ).use { statement ->
                statement.setLong(1, count)
                statement.setLong(2, errors)
                statement.setString(3, scanId)
                statement.executeUpdate()
            }
        }
    }

    override fun claim(scanId: String): Boolean = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "UPDATE library_scan_job SET state = 'RUNNING', started_at = ? WHERE id = ? AND state = 'QUEUED'",
        ).use { statement ->
            statement.setTimestamp(1, Timestamp.from(Instant.now()))
            statement.setString(2, scanId)
            statement.executeUpdate() == 1
        }
    }

    override fun finish(scanId: String, state: String, count: Long, errors: Long) {
        dataSource.connection.use { connection ->
            connection.prepareStatement(
                "UPDATE library_scan_job SET state = ?, tracks_scanned = ?, error_count = ?, finished_at = ? WHERE id = ?",
            ).use { statement ->
                statement.setString(1, state)
                statement.setLong(2, count)
                statement.setLong(3, errors)
                statement.setTimestamp(4, Timestamp.from(Instant.now()))
                statement.setString(5, scanId)
                statement.executeUpdate()
            }
        }
    }

    private fun ResultSet.toScan() = LibraryScan(
        getString("id"), getLong("library_id"), getString("state"), getLong("tracks_scanned"), getLong("error_count"),
        getTimestamp("started_at").toInstant(), getTimestamp("finished_at")?.toInstant(),
    )
}
