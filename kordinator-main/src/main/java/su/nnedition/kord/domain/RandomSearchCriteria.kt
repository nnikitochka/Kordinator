package su.nnedition.kord.domain

import java.time.Instant

/** Определяет критерии, используемые при создании случайных плейлистов. */
class RandomSearchCriteria(
    val count: Int,
    val genre: String?,
    val fromYear: Int?,
    val toYear: Int?,
    val musicFolders: List<MusicFolder>?,
    val minLastPlayedDate: Instant?,
    val maxLastPlayedDate: Instant?,
    val minAlbumRating: Int?,
    val maxAlbumRating: Int?,
    val minPlayCount: Int?,
    val maxPlayCount: Int?,
    val isShowStarredSongs: Boolean,
    val isShowUnstarredSongs: Boolean,
    val format: String?
) {
    /** Создаёт критерии без необязательных фильтров, включающие оба состояния отметки избранного. */
    constructor(
        count: Int,
        genre: String?,
        fromYear: Int?,
        toYear: Int?,
        musicFolders: List<MusicFolder>?
    ) : this(
        count, genre, fromYear, toYear, musicFolders,
        null, null, null, null, null, null, true, true, null
    )
}
