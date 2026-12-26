package su.nnedition.kord.dao.playlist

import javax.sql.DataSource
import su.nnedition.kord.dao.writeTransaction
import su.nnedition.kord.dao.AccountWorkScope
import su.nnedition.kord.repository.playlist.PlaylistReadScope
import su.nnedition.kord.repository.playlist.PlaylistWriteScope
import su.nnedition.kord.repository.playlist.UserPlaylistRepository

class UserPlaylistDao(private val dataSource: DataSource) : UserPlaylistRepository {
    override fun <T> read(action: PlaylistReadScope.() -> T): T =
        dataSource.connection.use { AccountWorkScope(it).use { scope -> PlaylistQueries(scope).action() } }

    override fun <T> write(action: PlaylistWriteScope.() -> T): T =
        dataSource.writeTransaction { AccountWorkScope(it).use { scope -> PlaylistWriter(scope).action() } }

    override fun delete(ownerId: Long, playlistId: Long): Boolean = dataSource.connection.use { connection ->
        connection.prepareStatement("DELETE FROM user_playlist WHERE id = ? AND owner_id = ?").use { statement ->
            statement.setLong(1, playlistId)
            statement.setLong(2, ownerId)
            statement.executeUpdate() == 1
        }
    }

    override fun readers(ownerId: Long, playlistId: Long): List<Long>? = dataSource.connection.use { connection ->
        PlaylistAccess.readers(connection, ownerId, playlistId)
    }

    override fun setReaders(ownerId: Long, playlistId: Long, userIds: List<Long>): List<Long>? {
        return dataSource.writeTransaction { connection ->
            PlaylistAccess.setReaders(connection, ownerId, playlistId, userIds)
        }
    }
}
