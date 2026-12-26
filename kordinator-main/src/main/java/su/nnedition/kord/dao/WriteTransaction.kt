package su.nnedition.kord.dao

import java.sql.Connection
import javax.sql.DataSource

internal inline fun <T> DataSource.writeTransaction(action: (Connection) -> T): T = connection.use { connection ->
    val previousAutoCommit = connection.autoCommit
    connection.autoCommit = false
    try {
        val result = action(connection)
        connection.commit()
        result
    } catch (failure: Throwable) {
        connection.rollback()
        throw failure
    } finally {
        connection.autoCommit = previousAutoCommit
    }
}
