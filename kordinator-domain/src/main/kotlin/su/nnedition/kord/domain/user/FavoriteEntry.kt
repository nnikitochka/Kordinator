package su.nnedition.kord.domain.user

/** Избранный элемент по действующему ключу медиакаталога: библиотека и имя. */
data class FavoriteEntry(val libraryId: Long, val name: String)
