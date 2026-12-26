package su.nnedition.kord.repository.lyrics

import su.nnedition.kord.domain.lyrics.LyricsFileSignature

/** Хранит снимок сигнатур сопутствующих файлов без текста песен. */
interface LyricsMetadataRepository {
    fun replaceAll(signatures: Map<Int, LyricsFileSignature>)
    fun hasLyrics(trackId: Int): Boolean
}
