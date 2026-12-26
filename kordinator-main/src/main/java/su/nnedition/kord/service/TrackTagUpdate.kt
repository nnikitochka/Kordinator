package su.nnedition.kord.service

/** Значения тегов, запрошенные для обновления медиафайла. */
data class TrackTagUpdate @JvmOverloads constructor(
    val mediaFileId: Int,
    val track: Int?,
    val artist: String?,
    val album: String?,
    val title: String?,
    val year: Int?,
    val genre: String?,
    val releaseDate: String? = null,
    val updateReleaseDate: Boolean = false,
    val fields: Set<String>? = null,
    val albumArtist: String? = null,
)
