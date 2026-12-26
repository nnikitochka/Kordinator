package su.nnedition.kord.repository.playback

import su.nnedition.kord.domain.Transcoding

/** Доступ к сохранённым конфигурациям транскодирования и их связям с проигрывателями. */
interface TranscodingRepository {
    val allTranscodings: List<Transcoding>
    fun getTranscodingsForPlayer(playerId: Int?): List<Transcoding>
    fun setTranscodingsForPlayer(playerId: Int?, transcodingIds: IntArray)
    fun createTranscoding(transcoding: Transcoding)
    fun deleteTranscoding(id: Int?)
    fun updateTranscoding(transcoding: Transcoding)
}
