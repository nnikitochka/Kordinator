package su.nnedition.kord.dao.user

import java.sql.Timestamp
import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.repository.user.UserRatingRepository

class UserRatingDao(private val dataSource: DataSource) : UserRatingRepository {
    override fun get(userId: Long, trackId: Long): Int? = dataSource.connection.use { connection ->
        connection.prepareStatement("SELECT rating FROM track_rating WHERE user_id = ? AND track_id = ?").use { statement ->
            statement.setLong(1, userId)
            statement.setLong(2, trackId)
            statement.executeQuery().use { rows -> if (rows.next()) rows.getInt("rating") else null }
        }
    }

    override fun save(userId: Long, trackId: Long, rating: Int?): Boolean {
        return dataSource.connection.use { connection ->
            if (rating == null) {
                connection.prepareStatement("DELETE FROM track_rating WHERE user_id = ? AND track_id = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.setLong(2, trackId)
                    statement.executeUpdate()
                }
            } else {
                val updated = connection.prepareStatement(
                    "UPDATE track_rating SET rating = ?, updated_at = ? WHERE user_id = ? AND track_id = ?",
                ).use { statement ->
                    statement.setInt(1, rating)
                    statement.setTimestamp(2, Timestamp.from(Instant.now()))
                    statement.setLong(3, userId)
                    statement.setLong(4, trackId)
                    statement.executeUpdate()
                }
                if (updated == 0) {
                    connection.prepareStatement(
                        "INSERT INTO track_rating (user_id, track_id, rating, updated_at) VALUES (?, ?, ?, ?)",
                    ).use { statement ->
                        statement.setLong(1, userId)
                        statement.setLong(2, trackId)
                        statement.setInt(3, rating)
                        statement.setTimestamp(4, Timestamp.from(Instant.now()))
                        statement.executeUpdate()
                    }
                }
            }
            true
        }
    }

    override fun getAlbum(userId: Long, libraryId: Long, albumName: String): Int? = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT rating FROM album_rating WHERE user_id = ? AND library_id = ? AND album_name = ?",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setLong(2, libraryId)
            statement.setString(3, albumName)
            statement.executeQuery().use { rows -> if (rows.next()) rows.getInt("rating") else null }
        }
    }

    override fun saveAlbum(userId: Long, libraryId: Long, albumName: String, rating: Int?): Boolean {
        return dataSource.connection.use { connection ->
            if (rating == null) {
                connection.prepareStatement(
                    "DELETE FROM album_rating WHERE user_id = ? AND library_id = ? AND album_name = ?",
                ).use { statement ->
                    statement.setLong(1, userId)
                    statement.setLong(2, libraryId)
                    statement.setString(3, albumName)
                    statement.executeUpdate()
                }
            } else {
                val updatedAt = Timestamp.from(Instant.now())
                val updated = connection.prepareStatement(
                    "UPDATE album_rating SET rating = ?, updated_at = ? " +
                        "WHERE user_id = ? AND library_id = ? AND album_name = ?",
                ).use { statement ->
                    statement.setInt(1, rating)
                    statement.setTimestamp(2, updatedAt)
                    statement.setLong(3, userId)
                    statement.setLong(4, libraryId)
                    statement.setString(5, albumName)
                    statement.executeUpdate()
                }
                if (updated == 0) {
                    connection.prepareStatement(
                        "INSERT INTO album_rating (user_id, library_id, album_name, rating, updated_at) " +
                            "VALUES (?, ?, ?, ?, ?)",
                    ).use { statement ->
                        statement.setLong(1, userId)
                        statement.setLong(2, libraryId)
                        statement.setString(3, albumName)
                        statement.setInt(4, rating)
                        statement.setTimestamp(5, updatedAt)
                        statement.executeUpdate()
                    }
                }
            }
            true
        }
    }
}
