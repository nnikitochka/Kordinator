package su.nnedition.kord.dao.playlist

import su.nnedition.kord.dao.AccountWorkScope
import su.nnedition.kord.domain.playlist.StoredPlaylist
import su.nnedition.kord.repository.playlist.PlaylistWriteScope
import java.sql.Timestamp
import java.time.Instant

internal class PlaylistWriter(private val scope: AccountWorkScope) : PlaylistWriteScope {
    private val connection get() = scope.connection
    override fun owns(ownerId: Long, playlistId: Long): Boolean = PlaylistAccess.owns(connection, ownerId, playlistId)

    override fun create(ownerId: Long, name: String, visibility: String, description: String?, trackIds: List<Long>): StoredPlaylist {
        val now = Instant.now()
        val playlistId = connection.prepareStatement(
            "INSERT INTO user_playlist (owner_id, name, created_at, updated_at, visibility, description) VALUES (?, ?, ?, ?, ?, ?)",
            arrayOf("id"),
        ).use { statement ->
            statement.setLong(1, ownerId)
            statement.setString(2, name)
            statement.setTimestamp(3, Timestamp.from(now))
            statement.setTimestamp(4, Timestamp.from(now))
            statement.setString(5, visibility)
            statement.setString(6, description)
            statement.executeUpdate()
            statement.generatedKeys.use { keys ->
                check(keys.next()) { "Database did not return a playlist ID" }
                keys.getLong(1)
            }
        }
        replaceTracks(playlistId, trackIds)
        return checkNotNull(PlaylistQueries(scope).get(ownerId, playlistId)) { "Created playlist is not visible to its owner" }
    }

    override fun update(
        ownerId: Long, playlistId: Long, name: String, visibility: String, description: String?, trackIds: List<Long>,
    ): StoredPlaylist? {
        connection.prepareStatement(
            "UPDATE user_playlist SET name = ?, updated_at = ?, visibility = ?, description = ? WHERE id = ? AND owner_id = ?",
        ).use { statement ->
            statement.setString(1, name)
            statement.setTimestamp(2, Timestamp.from(Instant.now()))
            statement.setString(3, visibility)
            statement.setString(4, description)
            statement.setLong(5, playlistId)
            statement.setLong(6, ownerId)
            check(statement.executeUpdate() == 1)
        }
        replaceTracks(playlistId, trackIds)
        return PlaylistQueries(scope).get(ownerId, playlistId)
    }

    private fun replaceTracks(playlistId: Long, trackIds: List<Long>) {
        connection.prepareStatement("DELETE FROM user_playlist_track WHERE playlist_id = ?").use { statement ->
            statement.setLong(1, playlistId)
            statement.executeUpdate()
        }
        if (trackIds.isEmpty()) return
        connection.prepareStatement("INSERT INTO user_playlist_track (playlist_id, position, track_id) VALUES (?, ?, ?)").use { statement ->
            trackIds.forEachIndexed { position, trackId ->
                statement.setLong(1, playlistId)
                statement.setInt(2, position)
                statement.setLong(3, trackId)
                statement.addBatch()
            }
            statement.executeBatch()
        }
    }
}
