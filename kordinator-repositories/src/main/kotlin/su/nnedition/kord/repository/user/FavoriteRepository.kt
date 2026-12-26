package su.nnedition.kord.repository.user

import su.nnedition.kord.domain.user.FavoriteEntry

/** Доступ к избранному конкретной учётной записи. */
interface FavoriteRepository {
    fun trackIds(userId: Long, ordered: Boolean): List<Long>
    fun setTrack(userId: Long, trackId: Long, favorite: Boolean): Boolean
    fun albumIds(userId: Long): List<Long>
    fun setAlbum(userId: Long, albumId: Long, favorite: Boolean): Boolean
    fun artists(userId: Long): List<FavoriteEntry>
    fun setArtist(userId: Long, libraryId: Long, name: String, favorite: Boolean): Boolean
}
