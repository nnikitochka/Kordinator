package su.nnedition.kord.dao.user

import java.sql.Timestamp
import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.repository.user.UserRatingRepository

class UserRatingDao(private val dataSource: DataSource) : UserRatingRepository {
    override fun get(userId: Long, trackId: Long) = read("track_rating", "track_id", userId, trackId)
    override fun getAlbum(userId: Long, albumId: Long) = read("album_rating", "album_id", userId, albumId)

    override fun save(userId: Long, trackId: Long, rating: Int?) = write("track_rating", "track_id", userId, trackId, rating)
    override fun saveAlbum(userId: Long, albumId: Long, rating: Int?) = write("album_rating", "album_id", userId, albumId, rating)

    private fun read(table: String, column: String, userId: Long, id: Long): Int? = dataSource.connection.use { connection ->
        connection.prepareStatement("SELECT rating FROM $table WHERE user_id = ? AND $column = ?").use { statement ->
            statement.setLong(1, userId)
            statement.setLong(2, id)
            statement.executeQuery().use { rows -> if (rows.next()) rows.getInt("rating") else null }
        }
    }

    private fun write(table: String, column: String, userId: Long, id: Long, rating: Int?): Boolean {
        return dataSource.connection.use { connection ->
            if (rating == null) {
                connection.prepareStatement("DELETE FROM $table WHERE user_id = ? AND $column = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.setLong(2, id)
                    statement.executeUpdate()
                }
            } else {
                val updated = connection.prepareStatement(
                    "UPDATE $table SET rating = ?, updated_at = ? WHERE user_id = ? AND $column = ?",
                ).use { statement ->
                    statement.setInt(1, rating)
                    statement.setTimestamp(2, Timestamp.from(Instant.now()))
                    statement.setLong(3, userId)
                    statement.setLong(4, id)
                    statement.executeUpdate()
                }
                if (updated == 0) {
                    connection.prepareStatement(
                        "INSERT INTO $table (user_id, $column, rating, updated_at) VALUES (?, ?, ?, ?)",
                    ).use { statement ->
                        statement.setLong(1, userId)
                        statement.setLong(2, id)
                        statement.setInt(3, rating)
                        statement.setTimestamp(4, Timestamp.from(Instant.now()))
                        statement.executeUpdate()
                    }
                }
            }
            true
        }
    }
}
