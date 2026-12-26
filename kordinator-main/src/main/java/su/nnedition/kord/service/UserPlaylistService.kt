package su.nnedition.kord.service

import java.sql.Connection
import java.sql.Timestamp
import java.time.Instant
import javax.sql.DataSource
import su.nnedition.kord.domain.playlist.UserPlaylistSummary
import su.nnedition.kord.domain.playlist.UserPlaylist
import su.nnedition.kord.service.playlist.PlaylistAccess
import su.nnedition.kord.service.playlist.PlaylistQueries

/** Stores ordered playlists and account-scoped read access for the Ktor API. */
class UserPlaylistService(
    private val dataSource: DataSource,
    private val mediaCatalog: KtorCoreMediaCatalogService,
) {
    private val queries = PlaylistQueries(dataSource, mediaCatalog::tracksByCoreIds)

    fun getForRuntime(id: Long): UserPlaylist? =
        queries.getForRuntime(id)

    fun runtimeTrackIds(id: Long): List<Long> =
        queries.runtimeTrackIds(id)

    fun runtimeOwner(id: Long): String? =
        queries.runtimeOwner(id)

    fun importedSource(id: Long): String? =
        queries.importedSource(id)

    fun list(ownerId: Long, accessibleLibraryIds: Set<Long>? = null): List<UserPlaylistSummary> =
        queries.list(ownerId, accessibleLibraryIds)

    fun get(ownerId: Long, playlistId: Long, accessibleLibraryIds: Set<Long>? = null): UserPlaylist? =
        queries.get(ownerId, playlistId, accessibleLibraryIds)

    fun create(
        ownerId: Long,
        name: String,
        trackIds: List<Long>,
        accessibleLibraryIds: Set<Long>? = null,
        visibility: String = "PRIVATE",
        description: String? = null,
    ): UserPlaylist {
        val normalizedName = validate(name, trackIds)
        val normalizedVisibility = validateVisibility(visibility)
        return transaction { connection ->
            requireTracksExist(trackIds, accessibleLibraryIds)
            val now = Instant.now()
            val playlistId = connection.prepareStatement(
                "INSERT INTO user_playlist (owner_id, name, created_at, updated_at, visibility, description) VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf("id"),
            ).use { statement ->
                statement.setLong(1, ownerId)
                statement.setString(2, normalizedName)
                statement.setTimestamp(3, Timestamp.from(now))
                statement.setTimestamp(4, Timestamp.from(now))
                statement.setString(5, normalizedVisibility)
                statement.setString(6, validateDescription(description))
                statement.executeUpdate()
                statement.generatedKeys.use { keys ->
                    check(keys.next()) { "Database did not return a playlist ID" }
                    keys.getLong(1)
                }
            }
            replaceTracks(connection, playlistId, trackIds)
            queries.get(connection, ownerId, playlistId, accessibleLibraryIds) ?: error("Created playlist is not visible to its owner")
        }
    }

    fun update(
        ownerId: Long,
        playlistId: Long,
        name: String,
        trackIds: List<Long>,
        accessibleLibraryIds: Set<Long>? = null,
        visibility: String = "PRIVATE",
        description: String? = null,
    ): UserPlaylist? {
        val normalizedName = validate(name, trackIds)
        val normalizedVisibility = validateVisibility(visibility)
        return transaction { connection ->
            if (!PlaylistAccess.owns(connection, ownerId, playlistId)) return@transaction null
            requireTracksExist(trackIds, accessibleLibraryIds)
            connection.prepareStatement(
                "UPDATE user_playlist SET name = ?, updated_at = ?, visibility = ?, description = ? WHERE id = ? AND owner_id = ?",
            ).use { statement ->
                statement.setString(1, normalizedName)
                statement.setTimestamp(2, Timestamp.from(Instant.now()))
                statement.setString(3, normalizedVisibility)
                statement.setString(4, validateDescription(description))
                statement.setLong(5, playlistId)
                statement.setLong(6, ownerId)
                check(statement.executeUpdate() == 1)
            }
            replaceTracks(connection, playlistId, trackIds)
            queries.get(connection, ownerId, playlistId, accessibleLibraryIds)
        }
    }

    fun delete(ownerId: Long, playlistId: Long): Boolean = dataSource.connection.use { connection ->
        connection.prepareStatement("DELETE FROM user_playlist WHERE id = ? AND owner_id = ?").use { statement ->
            statement.setLong(1, playlistId)
            statement.setLong(2, ownerId)
            statement.executeUpdate() == 1
        }
    }

    fun readers(ownerId: Long, playlistId: Long): List<Long>? = dataSource.connection.use { connection ->
        PlaylistAccess.readers(connection, ownerId, playlistId)
    }

    fun setReaders(ownerId: Long, playlistId: Long, userIds: List<Long>): List<Long>? {
        require(userIds.size <= 1000) { "Too many playlist readers" }
        require(userIds.all { it > 0 } && userIds.distinct().size == userIds.size) { "Reader IDs must be unique positive user IDs" }
        return transaction { connection ->
            PlaylistAccess.setReaders(connection, ownerId, playlistId, userIds)
        }
    }

    private fun validate(name: String, trackIds: List<Long>): String {
        val normalized = name.trim()
        require(normalized.length in 1..200) { "Playlist name must contain between 1 and 200 characters" }
        require(trackIds.size <= MAX_TRACKS) { "Playlist contains too many tracks" }
        require(trackIds.all { it >= 0 }) { "Track IDs must be non-negative" }
        return normalized
    }

    private fun validateVisibility(visibility: String): String = visibility.uppercase().also {
        require(it == "PRIVATE" || it == "PUBLIC") { "Playlist visibility must be PRIVATE or PUBLIC" }
    }

    private fun validateDescription(description: String?): String? {
        require(description == null || description.length <= 4096) { "Playlist description is too long" }
        return description?.trim()?.takeIf(String::isNotEmpty)
    }

    private fun requireTracksExist(trackIds: List<Long>, accessibleLibraryIds: Set<Long>?) {
        require(mediaCatalog.tracksByCoreIds(trackIds, accessibleLibraryIds).size == trackIds.size) {
            "Track does not exist or is not accessible"
        }
    }

    private fun replaceTracks(connection: Connection, playlistId: Long, trackIds: List<Long>) {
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

    private fun <T> transaction(action: (Connection) -> T): T = dataSource.connection.use { connection ->
        connection.autoCommit = false
        try {
            action(connection).also { connection.commit() }
        } catch (failure: Throwable) {
            connection.rollback()
            throw failure
        }
    }

    private companion object {
        const val MAX_TRACKS = 5_000
    }
}
