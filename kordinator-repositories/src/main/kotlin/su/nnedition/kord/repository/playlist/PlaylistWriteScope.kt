package su.nnedition.kord.repository.playlist

import su.nnedition.kord.domain.playlist.StoredPlaylist

/** Область записи плейлистов, действующая только во время вызова write. */
interface PlaylistWriteScope {
    fun owns(ownerId: Long, playlistId: Long): Boolean
    fun create(ownerId: Long, name: String, visibility: String, description: String?, trackIds: List<Long>): StoredPlaylist
    fun update(ownerId: Long, playlistId: Long, name: String, visibility: String, description: String?, trackIds: List<Long>): StoredPlaylist?
}
