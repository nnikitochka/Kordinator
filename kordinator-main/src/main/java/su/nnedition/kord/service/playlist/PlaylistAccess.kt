package su.nnedition.kord.service.playlist

import java.sql.Connection

internal object PlaylistAccess {
    fun readers(connection: Connection, ownerId: Long, playlistId: Long): List<Long>? {
        if (!owns(connection, ownerId, playlistId)) return null
        return connection.prepareStatement("SELECT user_id FROM user_playlist_access WHERE playlist_id = ? ORDER BY user_id").use { statement ->
            statement.setLong(1, playlistId)
            statement.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getLong(1)) } }
        }
    }

    fun setReaders(connection: Connection, ownerId: Long, playlistId: Long, userIds: List<Long>): List<Long>? {
        if (!owns(connection, ownerId, playlistId)) return null
        val readers = userIds.filterNot { it == ownerId }
        val existingCount = connection.prepareStatement(
            "SELECT COUNT(*) FROM local_user WHERE id IN (${readers.ifEmpty { listOf(-1L) }.joinToString(",") { "?" }})",
        ).use { statement ->
            readers.ifEmpty { listOf(-1L) }.forEachIndexed { index, id -> statement.setLong(index + 1, id) }
            statement.executeQuery().use { rows -> rows.next(); rows.getInt(1) }
        }
        require(existingCount == readers.size) { "Reader account does not exist" }
        connection.prepareStatement("DELETE FROM user_playlist_access WHERE playlist_id = ?").use { statement ->
            statement.setLong(1, playlistId)
            statement.executeUpdate()
        }
        connection.prepareStatement("INSERT INTO user_playlist_access (playlist_id, user_id) VALUES (?, ?)").use { statement ->
            readers.forEach { userId ->
                statement.setLong(1, playlistId)
                statement.setLong(2, userId)
                statement.addBatch()
            }
            if (readers.isNotEmpty()) statement.executeBatch()
        }
        return readers
    }

    fun owns(connection: Connection, ownerId: Long, playlistId: Long): Boolean =
        connection.prepareStatement("SELECT 1 FROM user_playlist WHERE id = ? AND owner_id = ?").use { statement ->
            statement.setLong(1, playlistId)
            statement.setLong(2, ownerId)
            statement.executeQuery().use { it.next() }
        }
}
