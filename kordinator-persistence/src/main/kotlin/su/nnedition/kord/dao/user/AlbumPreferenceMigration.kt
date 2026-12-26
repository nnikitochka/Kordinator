package su.nnedition.kord.dao.user

import java.sql.Connection
import javax.sql.DataSource

/** Каталог и учётные записи могут находиться в разных базах. Перенос выполняется после обеих миграций. */
class AlbumPreferenceMigration(private val catalog: DataSource, private val accounts: DataSource) {
    fun migrate() {
        accounts.connection.use { connection ->
            connection.autoCommit = false
            try {
                val keys = pending(connection)
                if (keys.isNotEmpty()) {
                    val ids = resolve(keys)
                    for ((library, name) in keys) {
                        val id = ids[library to name]
                        transfer(connection, "favorite_album", "created_at", library, name, id)
                        transfer(connection, "album_rating", "rating, updated_at", library, name, id)
                    }
                }
                connection.commit()
            } catch (failure: Exception) {
                connection.rollback()
                throw failure
            }
        }
    }

    private fun pending(connection: Connection): Set<Pair<Long, String>> =
        connection.prepareStatement(
            "SELECT library_id, album_name FROM legacy_album_rating WHERE NOT unresolved " +
                "UNION SELECT library_id, album_name FROM legacy_favorite_album WHERE NOT unresolved"
        ).use { statement ->
            statement.executeQuery().use { rows ->
                buildSet { while (rows.next()) add(rows.getLong(1) to rows.getString(2)) }
            }
        }

    private fun resolve(keys: Set<Pair<Long, String>>): Map<Pair<Long, String>, Long> =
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
        connection: Connection, table: String, columns: String, library: Long, name: String, albumId: Long?,
    ) {
        val filter = " WHERE library_id = ? AND album_name = ? AND NOT unresolved"
        if (albumId != null) {
            connection.prepareStatement(
                "INSERT INTO $table (user_id, album_id, $columns) " +
                    "SELECT user_id, ?, $columns FROM legacy_$table" + filter
            ).use { statement ->
                statement.setLong(1, albumId)
                statement.setLong(2, library)
                statement.setString(3, name)
                statement.executeUpdate()
            }
        }
        // После удаления одного из одноимённых альбомов нельзя автоматически выбирать оставшийся.
        val action = if (albumId == null) "UPDATE legacy_$table SET unresolved = TRUE" else "DELETE FROM legacy_$table"
        connection.prepareStatement(action + filter).use { statement ->
            statement.setLong(1, library)
            statement.setString(2, name)
            statement.executeUpdate()
        }
    }
}
