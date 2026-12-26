package su.nnedition.kord.repository.user


/** Доступ к избранному конкретной учётной записи. */
interface FavoriteRepository {
    fun trackIds(userId: Long, ordered: Boolean): List<Long>
    fun setTrack(userId: Long, trackId: Long, favorite: Boolean): Boolean
    fun albumIds(userId: Long): List<Long>
    fun setAlbum(userId: Long, albumId: Long, favorite: Boolean): Boolean
    fun artistIds(userId: Long): List<Long>
    fun setArtist(userId: Long, artistId: Long, favorite: Boolean): Boolean
}
