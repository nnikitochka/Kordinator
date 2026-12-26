package su.nnedition.kord.dao.user

import java.sql.SQLException
import javax.sql.DataSource
import su.nnedition.kord.domain.user.TransferKind
import su.nnedition.kord.domain.user.UserTransferStatistics
import su.nnedition.kord.repository.user.UserTransferStatisticsRepository

class UserTransferStatisticsDao(private val dataSource: DataSource) : UserTransferStatisticsRepository {
    override fun all(): List<UserTransferStatistics> = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT u.username, COALESCE(s.streamed, 0), COALESCE(s.downloaded, 0), COALESCE(s.uploaded, 0) " +
                "FROM local_user u LEFT JOIN local_user_transfer_statistics s ON s.user_id = u.id ORDER BY u.username, u.id",
        ).use { statement ->
            statement.executeQuery().use { rows ->
                buildList { while (rows.next()) add(UserTransferStatistics(rows.getString(1), rows.getLong(2), rows.getLong(3), rows.getLong(4))) }
            }
        }
    }

    override fun increment(userId: Long, kind: TransferKind, bytes: Long): Result<Unit> = try {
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
        Result.success(Unit)
    } catch (failure: SQLException) {
        Result.failure(failure)
    }
}
