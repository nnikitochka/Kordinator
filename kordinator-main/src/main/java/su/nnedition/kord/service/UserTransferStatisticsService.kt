package su.nnedition.kord.service

import org.slf4j.LoggerFactory
import java.sql.SQLException
import javax.sql.DataSource

data class UserTransferStatistics(val username: String, val streamed: Long, val downloaded: Long, val uploaded: Long)

enum class TransferKind { STREAM, DOWNLOAD, UPLOAD }

/** Accumulated media transfer bytes for local accounts. */
class UserTransferStatisticsService(private val dataSource: DataSource) {
    fun all(): List<UserTransferStatistics> = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT u.username, COALESCE(s.streamed, 0), COALESCE(s.downloaded, 0), COALESCE(s.uploaded, 0) " +
                "FROM local_user u LEFT JOIN local_user_transfer_statistics s ON s.user_id = u.id ORDER BY u.username, u.id",
        ).use { statement ->
            statement.executeQuery().use { rows ->
                buildList { while (rows.next()) add(UserTransferStatistics(rows.getString(1), rows.getLong(2), rows.getLong(3), rows.getLong(4))) }
            }
        }
    }

    /** Counts bytes already transferred; failures to save statistics must not interrupt media delivery. */
    fun record(userId: Long, kind: TransferKind, bytes: Long) {
        if (bytes <= 0) return
        try {
            dataSource.connection.use { connection ->
                val column = when (kind) {
                    TransferKind.STREAM -> "streamed"
                    TransferKind.DOWNLOAD -> "downloaded"
                    TransferKind.UPLOAD -> "uploaded"
                }
                fun increment(): Int = connection.prepareStatement(
                    "UPDATE local_user_transfer_statistics SET $column = $column + ? WHERE user_id = ?",
                ).use { it.setLong(1, bytes); it.setLong(2, userId); it.executeUpdate() }
                if (increment() == 0) {
                    try {
                        connection.prepareStatement("INSERT INTO local_user_transfer_statistics (user_id, $column) VALUES (?, ?)").use {
                            it.setLong(1, userId); it.setLong(2, bytes); it.executeUpdate()
                        }
                    } catch (failure: SQLException) {
                        if (failure.sqlState?.startsWith("23") != true || increment() == 0) throw failure
                    }
                }
            }
        } catch (failure: SQLException) {
            log.warn("Failed to record user transfer statistics for account {}", userId, failure)
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(UserTransferStatisticsService::class.java)
    }
}
