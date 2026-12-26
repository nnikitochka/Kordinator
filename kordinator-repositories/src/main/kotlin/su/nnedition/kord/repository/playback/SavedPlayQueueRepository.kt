package su.nnedition.kord.repository.playback

import su.nnedition.kord.domain.playback.SavedPlayQueue

/** Сохраняет восстанавливаемую очередь проигрывания с порядком и повторениями треков. */
interface SavedPlayQueueRepository {
    fun get(userId: Long): SavedPlayQueue
    fun save(userId: Long, trackIds: List<Long>, currentTrackId: Long?, positionMillis: Long): SavedPlayQueue
    fun clear(userId: Long)
}
