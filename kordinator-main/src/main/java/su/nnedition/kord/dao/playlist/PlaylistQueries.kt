package su.nnedition.kord.dao.playlist

import java.sql.Connection
import java.sql.ResultSet
import java.time.Instant

internal data class StoredPlaylist(
    val id: Long,
    val name: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val visibility: String,
    val description: String?,
    val trackIds: List<Long>,
)

internal class PlaylistQueries(private val connection: Connection) {
    fun trackIds(id: Long): List<Long> =
        connection.prepareStatement("SELECT track_id FROM user_playlist_track WHERE playlist_id = ? ORDER BY position").use { statement ->
            statement.setLong(1, id)
            statement.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getLong(1)) } }
        }

    fun owner(id: Long): String? =
        connection.prepareStatement("SELECT u.username FROM user_playlist p JOIN local_user u ON u.id = p.owner_id WHERE p.id = ?").use { statement ->
            statement.setLong(1, id)
            statement.executeQuery().use { rows -> if (rows.next()) rows.getString(1) else null }
        }

    fun importedSource(id: Long): String? =
        connection.prepareStatement("SELECT imported_from FROM legacy_playlist_import WHERE playlist_id = ?").use { statement ->
            statement.setLong(1, id)
            statement.executeQuery().use { rows -> if (rows.next()) rows.getString(1) else null }
        }

    fun <T> list(userId: Long, transform: (StoredPlaylist) -> T): List<T> =
        connection.prepareStatement("$SELECT WHERE $VISIBLE ORDER BY p.name, p.id").use { statement ->
            statement.setLong(1, userId)
            statement.setLong(2, userId)
            statement.executeQuery().use { rows ->
                buildList { while (rows.next()) add(transform(rows.readPlaylist())) }
            }
        }

    fun get(userId: Long, id: Long): StoredPlaylist? =
        connection.prepareStatement("$SELECT WHERE p.id = ? AND ($VISIBLE)").use { statement ->
            statement.setLong(1, id)
            statement.setLong(2, userId)
            statement.setLong(3, userId)
            statement.executeQuery().use { rows -> if (rows.next()) rows.readPlaylist() else null }
        }

    fun getForRuntime(id: Long): StoredPlaylist? =
        connection.prepareStatement("$SELECT WHERE p.id = ?").use { statement ->
            statement.setLong(1, id)
            statement.executeQuery().use { rows -> if (rows.next()) rows.readPlaylist() else null }
        }

    private fun ResultSet.readPlaylist() = StoredPlaylist(
        getLong("id"), getString("name"), getTimestamp("created_at").toInstant(), getTimestamp("updated_at").toInstant(),
        getString("visibility"), getString("description"), trackIds(getLong("id")),
    )

    private companion object {
        const val SELECT = "SELECT p.id, p.name, p.created_at, p.updated_at, p.visibility, p.description FROM user_playlist p"
        const val VISIBLE = "p.owner_id = ? OR p.visibility = 'PUBLIC' OR " +
            "EXISTS (SELECT 1 FROM user_playlist_access a WHERE a.playlist_id = p.id AND a.user_id = ?)"
    }
}
