package su.nnedition.kord.service

import su.nnedition.kord.domain.playlist.StoredPlaylist
import su.nnedition.kord.repository.playlist.UserPlaylistRepository
import su.nnedition.kord.domain.playlist.UserPlaylist
import su.nnedition.kord.domain.playlist.UserPlaylistSummary

/** Хранит упорядоченные плейлисты и права чтения на уровне аккаунта для API Ktor. */
class UserPlaylistService(
    private val playlists: UserPlaylistRepository,
    private val mediaCatalog: MediaCatalogService,
) {
    fun getForRuntime(id: Long): UserPlaylist? = playlists.read { getForRuntime(id)?.resolve(null) }

    fun runtimeTrackIds(id: Long): List<Long> = playlists.read { trackIds(id) }

    fun runtimeOwner(id: Long): String? = playlists.read { owner(id) }

    fun importedSource(id: Long): String? = playlists.read { importedSource(id) }

    fun list(ownerId: Long, accessibleLibraryIds: Set<Long>? = null): List<UserPlaylistSummary> =
        playlists.read {
            list(ownerId) { row ->
                val count = mediaCatalog.tracksByCoreIds(row.trackIds, accessibleLibraryIds).size
                UserPlaylistSummary(row.id, row.name, row.createdAt, row.updatedAt, count, row.visibility, row.description)
            }
        }

    fun get(ownerId: Long, playlistId: Long, accessibleLibraryIds: Set<Long>? = null): UserPlaylist? =
        playlists.read { get(ownerId, playlistId)?.resolve(accessibleLibraryIds) }

    private fun StoredPlaylist.resolve(scope: Set<Long>?) = UserPlaylist(
        id, name, createdAt, updatedAt, mediaCatalog.tracksByCoreIds(trackIds, scope), visibility, description,
    )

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
        return playlists.write {
            requireTracksExist(trackIds, accessibleLibraryIds)
            create(ownerId, normalizedName, normalizedVisibility, validateDescription(description), trackIds)
                .resolve(accessibleLibraryIds)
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
        return playlists.write {
            if (!owns(ownerId, playlistId)) return@write null
            requireTracksExist(trackIds, accessibleLibraryIds)
            update(ownerId, playlistId, normalizedName, normalizedVisibility, validateDescription(description), trackIds)
                ?.resolve(accessibleLibraryIds)
        }
    }

    fun delete(ownerId: Long, playlistId: Long): Boolean = playlists.delete(ownerId, playlistId)

    fun readers(ownerId: Long, playlistId: Long): List<Long>? = playlists.readers(ownerId, playlistId)

    fun setReaders(ownerId: Long, playlistId: Long, userIds: List<Long>): List<Long>? {
        require(userIds.size <= 1000) { "Too many playlist readers" }
        require(userIds.all { it > 0 } && userIds.distinct().size == userIds.size) { "Reader IDs must be unique positive user IDs" }
        return playlists.setReaders(ownerId, playlistId, userIds)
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

    private companion object {
        const val MAX_TRACKS = 5_000
    }
}
