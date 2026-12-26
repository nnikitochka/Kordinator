package su.nnedition.kord.repository.user

/** Доступ к оценкам треков и альбомов учётных записей; null при сохранении удаляет оценку. */
interface UserRatingRepository {
    fun get(userId: Long, trackId: Long): Int?
    fun save(userId: Long, trackId: Long, rating: Int?): Boolean
    fun getAlbum(userId: Long, albumId: Long): Int?
    fun saveAlbum(userId: Long, albumId: Long, rating: Int?): Boolean
}
