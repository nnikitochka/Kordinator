package su.nnedition.kord.domain

import org.apache.commons.lang3.StringUtils
import java.util.concurrent.ConcurrentHashMap

/** Представляет список жанров. */
class Genres {
    private val genres = ConcurrentHashMap<String, Genre>()

    // Сохраняем исходный тег, а также каждый компонент многозначного тега жанров без пробелов по краям.
    fun incrementAlbumCount(genreName: String, separators: String) {
        increment(genreName, separators, album = true)
    }

    fun incrementSongCount(genreName: String, separators: String) {
        increment(genreName, separators, album = false)
    }

    fun getGenres(): List<Genre> = ArrayList(genres.values)

    private fun increment(genreName: String, separators: String, album: Boolean) {
        val splitGenres = StringUtils.split(genreName, separators)
        if (splitGenres.size > 1) {
            splitGenres.forEach { splitGenre ->
                val name = StringUtils.trim(splitGenre)
                if (StringUtils.isNotBlank(name)) {
                    increment(name, album)
                }
            }
        }
        increment(genreName, album)
    }

    private fun increment(name: String, album: Boolean) {
        val genre = genres.computeIfAbsent(name) { Genre(it) }
        if (album) genre.incrementAlbumCount() else genre.incrementSongCount()
    }
}
