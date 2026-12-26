package su.nnedition.kord.dao.user

import java.sql.SQLException
import java.sql.Timestamp
import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.domain.user.FavoriteEntry
import su.nnedition.kord.domain.user.FavoriteTarget
import su.nnedition.kord.repository.user.FavoriteRepository

class FavoriteDao(private val dataSource: DataSource) : FavoriteRepository {
    private enum class TargetTable(val table: String, val column: String) {
        ALBUM("favorite_album", "album_name"),
        ARTIST("favorite_artist", "artist_name"),
    }

    private fun tableFor(target: FavoriteTarget): TargetTable = when (target) {
        FavoriteTarget.ALBUM -> TargetTable.ALBUM
        FavoriteTarget.ARTIST -> TargetTable.ARTIST
    }

    override fun trackIds(userId: Long, ordered: Boolean): List<Long> = dataSource.connection.use { connection ->
        val order = if (ordered) " ORDER BY created_at DESC, track_id" else ""
        connection.prepareStatement("SELECT track_id FROM favorite_track WHERE user_id = ?" + order).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getLong(1)) } }
        }
    }

    override fun setTrack(userId: Long, trackId: Long, favorite: Boolean): Boolean {
        return dataSource.connection.use { connection ->
            if (favorite) {
                val alreadyFavorite = connection.prepareStatement(
                    "SELECT 1 FROM favorite_track WHERE user_id = ? AND track_id = ?",
                ).use { statement ->
                    statement.setLong(1, userId)
                    statement.setLong(2, trackId)
                    statement.executeQuery().use { it.next() }
                }
                if (!alreadyFavorite) {
                    try {
                        connection.prepareStatement(
                            "INSERT INTO favorite_track (user_id, track_id, created_at) VALUES (?, ?, ?)",
                        ).use { statement ->
                            statement.setLong(1, userId)
                            statement.setLong(2, trackId)
                            statement.setTimestamp(3, Timestamp.from(Instant.now()))
                            statement.executeUpdate()
                        }
                    } catch (failure: SQLException) {
                        if (failure.sqlState?.startsWith("23") != true) throw failure
                    }
                }
            } else {
                connection.prepareStatement("DELETE FROM favorite_track WHERE user_id = ? AND track_id = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.setLong(2, trackId)
                    statement.executeUpdate()
                }
            }
            true
        }
    }

    override fun entries(userId: Long, target: FavoriteTarget): List<FavoriteEntry> = dataSource.connection.use { connection ->
        val targetTable = tableFor(target)
        val table = targetTable.table
        val nameColumn = targetTable.column
        connection.prepareStatement(
            "SELECT library_id, $nameColumn FROM $table WHERE user_id = ? ORDER BY created_at DESC, library_id, $nameColumn",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) {
                        add(FavoriteEntry(rows.getLong("library_id"), rows.getString(nameColumn)))
                    }
                }
            }
        }
    }

    override fun setEntry(userId: Long, libraryId: Long, name: String, favorite: Boolean, target: FavoriteTarget): Boolean {
        val targetTable = tableFor(target)
        val table = targetTable.table
        val nameColumn = targetTable.column
        if (!favorite) {
            dataSource.connection.use { connection ->
                connection.prepareStatement("DELETE FROM $table WHERE user_id = ? AND library_id = ? AND $nameColumn = ?").use { statement ->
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
                    "INSERT INTO $table (user_id, library_id, $nameColumn, created_at) VALUES (?, ?, ?, ?)",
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
