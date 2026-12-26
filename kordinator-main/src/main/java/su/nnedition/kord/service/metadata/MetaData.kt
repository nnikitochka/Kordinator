package su.nnedition.kord.service.metadata

import su.nnedition.kord.model.ReleaseDate

import java.util.Collections

/** Теги и сведения о потоках, прочитанные из медиафайла. */
class MetaData {
    var discNumber: Int? = null
    var trackNumber: Int? = null
    var title: String? = null
    var artist: String? = null
    /** Отдельные значения тега ARTIST, хранящиеся отдельно от прежнего основного поля исполнителя. */
    var artists: List<String> = emptyList()
    /** Когда исполнитель не редактируется, нужно сохранить все исходные поля ARTIST. */
    var updateArtist: Boolean = true
    var albumArtist: String? = null
    var albumName: String? = null
    var genre: String? = null
    var year: Int? = null
    var releaseDate: ReleaseDate? = null
    /** Заменить или удалить YEAR можно только явным запросом на редактирование тегов. */
    var updateReleaseDate: Boolean = false
    /** Заменить или удалить ALBUM_ARTIST можно только явным запросом на редактирование тегов. */
    var updateAlbumArtist: Boolean = true
    var bitRate: Int? = null
    var variableBitRate: Boolean = false
    var duration: Double? = null
    var width: Int? = null
    var height: Int? = null
    var musicBrainzReleaseId: String? = null
    var musicBrainzRecordingId: String? = null

    private val mutableTracks = ArrayList<Track>()
    val tracks: List<Track> = Collections.unmodifiableList(mutableTracks)
    val audioTracks: List<Track> get() = mutableTracks.filter { it.isAudio }.toMutableList()
    val videoTracks: List<Track> get() = mutableTracks.filter { it.isVideo }.toMutableList()
    val subtitleTracks: List<Track> get() = mutableTracks.filter { it.isSubtitle }.toMutableList()

    fun addTrack(track: Track) {
        mutableTracks.add(track)
    }
}
