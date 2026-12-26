package su.nnedition.kord.dao.user

import java.sql.Connection
import javax.sql.DataSource

/** Каталог и учётные записи могут находиться в разных базах. Перенос выполняется после обеих миграций. */
class CatalogPreferenceMigration(private val catalog: DataSource, private val accounts: DataSource) {
    fun migrate() {
        accounts.connection.use { connection ->
            connection.autoCommit = false
            try {
                val keys = pendingAlbums(connection)
                if (keys.isNotEmpty()) {
                    val ids = resolveAlbums(keys)
                    for ((library, name) in keys) {
                        val id = ids[library to name]
                        transfer(connection, "favorite_album", "created_at", library, name, id)
                        transfer(connection, "album_rating", "rating, updated_at", library, name, id)
                    }
                }
                migrateArtists(connection)
                connection.commit()
            } catch (failure: Exception) {
                connection.rollback()
                throw failure
            }
        }
    }

    private fun migrateArtists(connection: Connection) {
        val pending = connection.prepareStatement(
            "SELECT DISTINCT library_id, artist_name FROM legacy_favorite_artist WHERE NOT unresolved"
        ).use { statement ->
            statement.executeQuery().use { rows ->
                buildList { while (rows.next()) add(rows.getLong(1) to rows.getString(2)) }
            }
        }
        if (pending.isEmpty()) return
        catalog.connection.use { source ->
            source.prepareStatement("SELECT id FROM artist WHERE folder_id = ? AND name = ?").use { lookup ->
                for ((library, name) in pending) {
                    lookup.setLong(1, library)
                    lookup.setString(2, name)
                    val id = lookup.executeQuery().use { rows -> if (rows.next()) rows.getLong(1) else null }
                    transfer(connection, "favorite_artist", "created_at", library, name, id, "artist")
                }
            }
        }
    }

    private fun pendingAlbums(connection: Connection): Set<Pair<Long, String>> =
        connection.prepareStatement(
            "SELECT library_id, album_name FROM legacy_album_rating WHERE NOT unresolved " +
                "UNION SELECT library_id, album_name FROM legacy_favorite_album WHERE NOT unresolved"
        ).use { statement ->
            statement.executeQuery().use { rows ->
                buildSet { while (rows.next()) add(rows.getLong(1) to rows.getString(2)) }
            }
        }

    private fun resolveAlbums(keys: Set<Pair<Long, String>>): Map<Pair<Long, String>, Long> =
        catalog.connection.use { connection ->
            connection.prepareStatement(
                "SELECT folder_id, album, MIN(album_id) FROM media_file WHERE album_id IS NOT NULL " +
                    "GROUP BY folder_id, album HAVING COUNT(DISTINCT album_id) = 1"
            ).use { statement ->
                statement.executeQuery().use { rows ->
                    buildMap {
                        while (rows.next()) {
                            val key = rows.getLong(1) to rows.getString(2)
                            if (key in keys) put(key, rows.getLong(3))
                        }
                    }
                }
            }
        }

    private fun transfer(
        connection: Connection, table: String, columns: String, library: Long, name: String, id: Long?,
        entity: String = "album",
    ) {
        val filter = " WHERE library_id = ? AND ${entity}_name = ? AND NOT unresolved"
        if (id != null) {
            connection.prepareStatement(
                "INSERT INTO $table (user_id, ${entity}_id, $columns) " +
                    "SELECT user_id, ?, $columns FROM legacy_$table" + filter
            ).use { statement ->
                statement.setLong(1, id)
                statement.setLong(2, library)
                statement.setString(3, name)
                statement.executeUpdate()
            }
        }
        // После удаления одного из одноимённых альбомов нельзя автоматически выбирать оставшийся.
        val action = if (id == null) "UPDATE legacy_$table SET unresolved = TRUE" else "DELETE FROM legacy_$table"
        connection.prepareStatement(action + filter).use { statement ->
            statement.setLong(1, library)
            statement.setString(2, name)
            statement.executeUpdate()
        }
    }
}
