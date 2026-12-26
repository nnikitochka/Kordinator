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

    fun getAlbum(userId: Long, libraryId: Long, albumName: String): Int? = ratings.getAlbum(userId, libraryId, albumName)

    fun setAlbum(
        userId: Long,
        libraryId: Long,
        albumName: String,
        rating: Int,
        accessibleLibraryIds: Set<Long>? = null,
    ): Boolean {
        require(rating in 0..5) { "Rating must be between 0 and 5" }
        require(libraryId >= 0) { "Library ID must be non-negative" }
        require(albumName.isNotBlank() && albumName.length <= 512) { "Album name must contain 1 to 512 characters" }
        if (accessibleLibraryIds?.contains(libraryId) == false || mediaCatalog.album(libraryId, albumName, accessibleLibraryIds) == null) {
            return false
        }
        return ratings.saveAlbum(userId, libraryId, albumName, rating.takeUnless { it == 0 })
    }
}
