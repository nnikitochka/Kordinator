package su.nnedition.kord.repository.playlist

import su.nnedition.kord.domain.playlist.StoredPlaylist

/** Область чтения плейлистов, действующая только во время вызова read. */
interface PlaylistReadScope {
    fun trackIds(id: Long): List<Long>
    fun owner(id: Long): String?
    fun importedSource(id: Long): String?
    fun <T> list(userId: Long, transform: (StoredPlaylist) -> T): List<T>
    fun get(userId: Long, id: Long): StoredPlaylist?
    fun getForRuntime(id: Long): StoredPlaylist?
}
