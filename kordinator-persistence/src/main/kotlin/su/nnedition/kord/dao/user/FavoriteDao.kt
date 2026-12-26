package su.nnedition.kord.dao.user

import java.sql.SQLException
import java.sql.Timestamp
import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.domain.user.FavoriteEntry
import su.nnedition.kord.repository.user.FavoriteRepository

class FavoriteDao(private val dataSource: DataSource) : FavoriteRepository {
    override fun trackIds(userId: Long, ordered: Boolean) = ids("favorite_track", "track_id", userId, ordered)
    override fun albumIds(userId: Long) = ids("favorite_album", "album_id", userId, true)

    override fun setTrack(userId: Long, trackId: Long, favorite: Boolean) =
        set("favorite_track", "track_id", userId, trackId, favorite)

    override fun setAlbum(userId: Long, albumId: Long, favorite: Boolean) =
        set("favorite_album", "album_id", userId, albumId, favorite)

    private fun ids(table: String, column: String, userId: Long, ordered: Boolean) = dataSource.connection.use { connection ->
        val order = if (ordered) " ORDER BY created_at DESC, $column" else ""
        connection.prepareStatement("SELECT $column FROM $table WHERE user_id = ?" + order).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getLong(1)) } }
        }
    }

    private fun set(table: String, column: String, userId: Long, id: Long, favorite: Boolean): Boolean {
        return dataSource.connection.use { connection ->
            if (favorite) {
                val alreadyFavorite = connection.prepareStatement(
                    "SELECT 1 FROM $table WHERE user_id = ? AND $column = ?",
                ).use { statement ->
                    statement.setLong(1, userId)
                    statement.setLong(2, id)
                    statement.executeQuery().use { it.next() }
                }
                if (!alreadyFavorite) {
                    try {
                        connection.prepareStatement(
                            "INSERT INTO $table (user_id, $column, created_at) VALUES (?, ?, ?)",
                        ).use { statement ->
                            statement.setLong(1, userId)
                            statement.setLong(2, id)
                            statement.setTimestamp(3, Timestamp.from(Instant.now()))
                            statement.executeUpdate()
                        }
                    } catch (failure: SQLException) {
                        if (failure.sqlState?.startsWith("23") != true) throw failure
                    }
                }
            } else {
                connection.prepareStatement("DELETE FROM $table WHERE user_id = ? AND $column = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.setLong(2, id)
                    statement.executeUpdate()
                }
            }
            true
        }
    }

    override fun artists(userId: Long): List<FavoriteEntry> = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT library_id, artist_name FROM favorite_artist WHERE user_id = ? ORDER BY created_at DESC, library_id, artist_name",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) {
                        add(FavoriteEntry(rows.getLong("library_id"), rows.getString("artist_name")))
                    }
                }
            }
        }
    }

    override fun setArtist(userId: Long, libraryId: Long, name: String, favorite: Boolean): Boolean {
        if (!favorite) {
            dataSource.connection.use { connection ->
                connection.prepareStatement("DELETE FROM favorite_artist WHERE user_id = ? AND library_id = ? AND artist_name = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.setLong(2, libraryId)
                    statement.setString(3, name)
                    statement.executeUpdate()
                }
            }
            return true
        }
        try {
            dataSource.connection.use { connection ->
                connection.prepareStatement(
                    "INSERT INTO favorite_artist (user_id, library_id, artist_name, created_at) VALUES (?, ?, ?, ?)",
                ).use { statement ->
                    statement.setLong(1, userId)
                    statement.setLong(2, libraryId)
                    statement.setString(3, name)
                    statement.setTimestamp(4, Timestamp.from(Instant.now()))
                    statement.executeUpdate()
                }
            }
        } catch (failure: SQLException) {
            if (failure.sqlState?.startsWith("23") != true) throw failure
        }
        return true
    }
}
