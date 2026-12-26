package su.nnedition.kord.service.playlist

import java.sql.Connection
import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.domain.playlist.UserPlaylist
import su.nnedition.kord.domain.playlist.UserPlaylistSummary
import su.nnedition.kord.domain.catalog.CatalogTrack

internal class PlaylistQueries(
    private val dataSource: DataSource,
    private val resolveTracks: (List<Long>, Set<Long>?) -> List<CatalogTrack>,
) {
    fun getForRuntime(id: Long): UserPlaylist? = dataSource.connection.use { runtimeGet(it, id) }

    fun runtimeTrackIds(id: Long): List<Long> = dataSource.connection.use { connection -> trackIds(connection, id) }

    private fun trackIds(connection: Connection, id: Long): List<Long> =
        connection.prepareStatement("SELECT track_id FROM user_playlist_track WHERE playlist_id=? ORDER BY position").use { statement ->
            statement.setLong(1, id)
            statement.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getLong(1)) } }
        }

    fun runtimeOwner(id: Long): String? = dataSource.connection.use { connection ->
        connection.prepareStatement("SELECT u.username FROM user_playlist p JOIN local_user u ON u.id=p.owner_id WHERE p.id=?").use { statement ->
            statement.setLong(1, id)
            statement.executeQuery().use { rows -> if (rows.next()) rows.getString(1) else null }
        }
    }

    fun importedSource(id: Long): String? = dataSource.connection.use { connection ->
        connection.prepareStatement("SELECT imported_from FROM legacy_playlist_import WHERE playlist_id=?").use { statement ->
            statement.setLong(1, id)
            statement.executeQuery().use { rows -> if (rows.next()) rows.getString(1) else null }
        }
    }

    fun list(ownerId: Long, accessibleLibraryIds: Set<Long>?): List<UserPlaylistSummary> = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT p.id, p.name, p.created_at, p.updated_at, p.visibility, p.description " +
                "FROM user_playlist p WHERE p.owner_id = ? OR p.visibility = 'PUBLIC' OR " +
                "EXISTS (SELECT 1 FROM user_playlist_access a WHERE a.playlist_id = p.id AND a.user_id = ?) " +
                "ORDER BY p.name, p.id",
        ).use { statement ->
            statement.setLong(1, ownerId)
            statement.setLong(2, ownerId)
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) {
                        val playlistId = rows.getLong("id")
                        val playlist = get(connection, ownerId, playlistId, accessibleLibraryIds)
                        add(
                            UserPlaylistSummary(
                                playlistId, rows.getString("name"), rows.getTimestamp("created_at").toInstant(),
                                rows.getTimestamp("updated_at").toInstant(), playlist?.tracks?.size ?: 0,
                                rows.getString("visibility"), rows.getString("description"),
                            )
                        )
                    }
                }
            }
        }
    }

    fun get(ownerId: Long, playlistId: Long, accessibleLibraryIds: Set<Long>?): UserPlaylist? = dataSource.connection.use { connection ->
        get(connection, ownerId, playlistId, accessibleLibraryIds)
    }

    fun get(connection: Connection, ownerId: Long, playlistId: Long, accessibleLibraryIds: Set<Long>?): UserPlaylist? {
        val header = connection.prepareStatement(
            "SELECT p.name, p.created_at, p.updated_at, p.visibility, p.description FROM user_playlist p " +
                "WHERE p.id = ? AND (p.owner_id = ? OR p.visibility = 'PUBLIC' OR " +
                "EXISTS (SELECT 1 FROM user_playlist_access a WHERE a.playlist_id = p.id AND a.user_id = ?))",
        ).use { statement ->
            statement.setLong(1, playlistId)
            statement.setLong(2, ownerId)
            statement.setLong(3, ownerId)
            statement.executeQuery().use { rows ->
                if (rows.next()) PlaylistHeader(
                    rows.getString(1), rows.getTimestamp(2).toInstant(), rows.getTimestamp(3).toInstant(),
                    rows.getString(4), rows.getString(5),
                ) else null
            }
        } ?: return null

        val coreTrackIds = trackIds(connection, playlistId)
        val tracks = resolveTracks(coreTrackIds, accessibleLibraryIds)
        return UserPlaylist(playlistId, header.name, header.createdAt, header.updatedAt, tracks, header.visibility, header.description)
    }

    private fun runtimeGet(connection: Connection, playlistId: Long): UserPlaylist? {
        val header = connection.prepareStatement("SELECT name,created_at,updated_at,visibility,description FROM user_playlist WHERE id=?").use { statement ->
            statement.setLong(1, playlistId)
            statement.executeQuery().use { rows -> if (rows.next()) PlaylistHeader(
                rows.getString(1), rows.getTimestamp(2).toInstant(), rows.getTimestamp(3).toInstant(), rows.getString(4), rows.getString(5),
            ) else null }
        } ?: return null
        val ids = trackIds(connection, playlistId)
        return UserPlaylist(playlistId, header.name, header.createdAt, header.updatedAt, resolveTracks(ids, null), header.visibility, header.description)
    }

    private data class PlaylistHeader(
        val name: String,
        val createdAt: Instant,
        val updatedAt: Instant,
        val visibility: String,
        val description: String?,
    )
}
