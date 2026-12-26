package su.nnedition.kord.service.lyrics

import su.nnedition.kord.repository.lyrics.LyricsMetadataRepository
import su.nnedition.kord.service.MediaCatalogService
import su.nnedition.kord.service.media.MediaFolderService

/** Читает индексированные метаданные сопутствующего файла и возвращает его текущее содержимое для доступного трека. */
class TrackLyricsService(
    private val catalog: MediaCatalogService,
    private val folders: MediaFolderService,
    private val metadata: LyricsMetadataRepository,
    private val lyricsSearch: LyricsSearchService? = null,
    private val reader: LyricsFileReader = LyricsFileReader(),
) {
    fun get(trackId: Long, accessibleLibraries: Set<Long>?): TrackLyrics? {
        val track = catalog.track(trackId, accessibleLibraries) ?: return null
        if (track.id !in 0..Int.MAX_VALUE.toLong() || !metadata.hasLyrics(track.id.toInt())) return null
        val folderId = track.libraryId.takeIf { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }?.toInt() ?: return null
        val folder = folders.getMusicFolderById(folderId) ?: return null
        val result = reader.read(folder.path, track.relativePath)
        if (result !is LyricsFileReader.ReadResult.Found) return null
        return TrackLyrics(result.document.offsetMillis ?: 0L, result.document.lines.map { TrackLyricLine(it.startMs, it.text) })
    }

    fun search(query: String, offset: Int, limit: Int, accessibleLibraries: Set<Long>?): LyricsSearchService.Result? =
        lyricsSearch?.search(query, offset, limit, accessibleLibraries)

    data class TrackLyrics(val offsetMillis: Long, val lines: List<TrackLyricLine>)
    data class TrackLyricLine(val startMs: Long, val text: String)
}
