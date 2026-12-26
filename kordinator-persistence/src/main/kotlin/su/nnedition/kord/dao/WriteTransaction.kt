package su.nnedition.kord.dao

import java.sql.Connection
import javax.sql.DataSource

inline fun <T> DataSource.writeTransaction(action: (Connection) -> T): T =
    connection.use { it.writeTransaction(action) }

inline fun <T> Connection.writeTransaction(action: (Connection) -> T): T {
    val previousAutoCommit = autoCommit
    autoCommit = false
    return try {
        val result = action(this)
        commit()
        result
    } catch (failure: Throwable) {
        rollback()
        throw failure
    } finally {
        autoCommit = previousAutoCommit
    }
}
