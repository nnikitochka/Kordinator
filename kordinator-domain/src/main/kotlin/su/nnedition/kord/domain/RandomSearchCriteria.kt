package su.nnedition.kord.domain

/** Определяет критерии, используемые при создании случайных плейлистов. */
class RandomSearchCriteria(
    val count: Int,
    val genre: String?,
    val fromYear: Int?,
    val toYear: Int?,
    val musicFolders: List<MusicFolder>?,
)
