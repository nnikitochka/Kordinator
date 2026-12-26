package su.nnedition.kord.dao.auth

import su.nnedition.kord.repository.auth.LibraryAccessRepository
import java.sql.Connection
import javax.sql.DataSource
import su.nnedition.kord.dao.writeTransaction

internal class LibraryAccessDao(private val source: DataSource) : LibraryAccessRepository {
    override fun replace(userId: Long, libraryIds: Set<Long>): Boolean = source.writeTransaction { connection ->
        if (!connection.hasUser(userId)) return@writeTransaction false
        connection.prepareStatement("DELETE FROM local_user_library WHERE user_id = ?").use { statement ->
            statement.setLong(1, userId)
            statement.executeUpdate()
        }
        if (libraryIds.isNotEmpty()) {
            connection.prepareStatement("INSERT INTO local_user_library (user_id, library_id) VALUES (?, ?)").use { statement ->
                libraryIds.forEach { libraryId ->
                    statement.setLong(1, userId)
                    statement.setLong(2, libraryId)
                    statement.addBatch()
                }
                statement.executeBatch()
            }
        }
        true
    }

    override fun allowedLibraries(userId: Long): Set<Long>? = source.connection.use { connection ->
        if (connection.hasUser(userId)) connection.libraryIds(userId) else null
    }

    override fun remove(libraryId: Long): Int = source.connection.use { connection ->
        connection.prepareStatement("DELETE FROM local_user_library WHERE library_id = ?").use { statement ->
            statement.setLong(1, libraryId)
            statement.executeUpdate()
        }
    }

    private fun Connection.hasUser(userId: Long): Boolean =
        prepareStatement("SELECT 1 FROM local_user WHERE id = ?").use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { it.next() }
        }
}

internal fun Connection.libraryIds(userId: Long): Set<Long> =
    prepareStatement("SELECT library_id FROM local_user_library WHERE user_id = ?").use { statement ->
        statement.setLong(1, userId)
        statement.executeQuery().use { rows -> buildSet { while (rows.next()) add(rows.getLong("library_id")) } }
    }
