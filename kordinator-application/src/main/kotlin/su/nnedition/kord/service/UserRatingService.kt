package su.nnedition.kord.service

import su.nnedition.kord.repository.user.UserRatingRepository

/** Хранит пользовательскую оценку трека каталога от 1 до 5; нулевая оценка удаляет её. */
class UserRatingService(
    private val ratings: UserRatingRepository,
    private val mediaCatalog: MediaCatalogService,
) {
    fun get(userId: Long, trackId: Long): Int? = ratings.get(userId, trackId)

    fun set(userId: Long, trackId: Long, rating: Int, accessibleLibraryIds: Set<Long>? = null): Boolean {
        require(rating in 0..5) { "Rating must be between 0 and 5" }
        if (mediaCatalog.track(trackId, accessibleLibraryIds) == null) return false
        return ratings.save(userId, trackId, rating.takeUnless { it == 0 })
    }

    fun getAlbum(userId: Long, albumId: Long): Int? = ratings.getAlbum(userId, albumId)

    fun setAlbum(
        userId: Long,
        albumId: Long,
        rating: Int,
        accessibleLibraryIds: Set<Long>? = null,
    ): Boolean {
        require(rating in 0..5) { "Rating must be between 0 and 5" }
        require(albumId >= 0) { "Album ID must be non-negative" }
        if (mediaCatalog.album(albumId, accessibleLibraryIds) == null) return false
        return ratings.saveAlbum(userId, albumId, rating.takeUnless { it == 0 })
    }
}
