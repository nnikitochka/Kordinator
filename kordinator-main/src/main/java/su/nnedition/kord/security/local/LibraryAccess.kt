package su.nnedition.kord.security.local

import javax.sql.DataSource

internal class LibraryAccess(
    private val dataSource: DataSource,
) {
    fun setAllowedLibraries(userId: Long, libraryIds: Set<Long>): Boolean {
        require(libraryIds.all { it >= 0 }) { "Library IDs must be non-negative" }
        dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                val exists = connection.prepareStatement("SELECT 1 FROM local_user WHERE id = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.executeQuery().use { it.next() }
                }
                if (!exists) {
                    connection.rollback()
                    return false
                }
                connection.prepareStatement("DELETE FROM local_user_library WHERE user_id = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.executeUpdate()
                }
                connection.prepareStatement(
                    "INSERT INTO local_user_library (user_id, library_id) VALUES (?, ?)",
                ).use { statement ->
                    libraryIds.forEach { libraryId ->
                        statement.setLong(1, userId)
                        statement.setLong(2, libraryId)
                        statement.addBatch()
                    }
                    if (libraryIds.isNotEmpty()) statement.executeBatch()
                }
                connection.commit()
                return true
            } catch (failure: Throwable) {
                connection.rollback()
                throw failure
            } finally {
                connection.autoCommit = true
            }
        }
    }

    fun allowedLibraries(userId: Long): Set<Long>? = dataSource.connection.use { connection ->
        val exists = connection.prepareStatement("SELECT 1 FROM local_user WHERE id = ?").use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { it.next() }
        }
        if (!exists) return@use null
        connection.prepareStatement("SELECT library_id FROM local_user_library WHERE user_id = ?").use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows -> buildSet { while (rows.next()) add(rows.getLong("library_id")) } }
        }
    }

    fun removeLibraryAccess(libraryId: Long): Int {
        require(libraryId >= 0) { "Library ID must be non-negative" }
        return dataSource.connection.use { connection ->
            connection.prepareStatement("DELETE FROM local_user_library WHERE library_id = ?").use { statement ->
                statement.setLong(1, libraryId)
                statement.executeUpdate()
            }
        }
    }
}
