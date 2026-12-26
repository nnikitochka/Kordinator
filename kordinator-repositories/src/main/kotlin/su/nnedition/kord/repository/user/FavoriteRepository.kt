package su.nnedition.kord.repository.user

import su.nnedition.kord.domain.user.FavoriteEntry
import su.nnedition.kord.domain.user.FavoriteTarget

/** Доступ к избранному конкретной учётной записи. */
interface FavoriteRepository {
    fun trackIds(userId: Long, ordered: Boolean): List<Long>
    fun setTrack(userId: Long, trackId: Long, favorite: Boolean): Boolean
    fun entries(userId: Long, target: FavoriteTarget): List<FavoriteEntry>
    fun setEntry(userId: Long, libraryId: Long, name: String, favorite: Boolean, target: FavoriteTarget): Boolean
}
