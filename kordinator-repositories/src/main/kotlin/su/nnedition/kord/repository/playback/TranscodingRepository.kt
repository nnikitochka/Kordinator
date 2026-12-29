package su.nnedition.kord.repository.playback

import su.nnedition.kord.domain.Transcoding

/** Доступ к сохранённым конфигурациям транскодирования. */
interface TranscodingRepository {
    val allTranscodings: List<Transcoding>
    fun createTranscoding(transcoding: Transcoding)
    fun deleteTranscoding(id: Int?)
    fun updateTranscoding(transcoding: Transcoding)
}
