package su.nnedition.kord.dao.playlist

import javax.sql.DataSource
import su.nnedition.kord.dao.writeTransaction

class UserPlaylistDao(private val dataSource: DataSource) {
    internal fun <T> read(action: PlaylistQueries.() -> T): T =
        dataSource.connection.use { PlaylistQueries(it).action() }

    internal fun <T> write(action: PlaylistWriter.() -> T): T =
        dataSource.writeTransaction { PlaylistWriter(it).action() }

    fun delete(ownerId: Long, playlistId: Long): Boolean = dataSource.connection.use { connection ->
        connection.prepareStatement("DELETE FROM user_playlist WHERE id = ? AND owner_id = ?").use { statement ->
            statement.setLong(1, playlistId)
            statement.setLong(2, ownerId)
            statement.executeUpdate() == 1
        }
    }

    fun readers(ownerId: Long, playlistId: Long): List<Long>? = dataSource.connection.use { connection ->
        PlaylistAccess.readers(connection, ownerId, playlistId)
    }

    fun setReaders(ownerId: Long, playlistId: Long, userIds: List<Long>): List<Long>? {
        return dataSource.writeTransaction { connection ->
            PlaylistAccess.setReaders(connection, ownerId, playlistId, userIds)
        }
    }
}
