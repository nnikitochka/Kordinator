package su.nnedition.kord.repository.playlist

interface UserPlaylistRepository {
    fun <T> read(action: PlaylistReadScope.() -> T): T

    /** Вся операция, включая проверку владельца и разрешение треков, завершается или откатывается целиком. */
    fun <T> write(action: PlaylistWriteScope.() -> T): T

    fun delete(ownerId: Long, playlistId: Long): Boolean
    fun readers(ownerId: Long, playlistId: Long): List<Long>?
    fun setReaders(ownerId: Long, playlistId: Long, userIds: List<Long>): List<Long>?
}
