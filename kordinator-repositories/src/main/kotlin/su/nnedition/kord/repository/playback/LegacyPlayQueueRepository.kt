package su.nnedition.kord.repository.playback

import su.nnedition.kord.domain.SavedPlayQueue

/** Доступ к сохранённой очереди прежнего проигрывателя, связанной с именем пользователя. */
interface LegacyPlayQueueRepository {
    fun getPlayQueue(username: String): SavedPlayQueue?
    fun savePlayQueue(playQueue: SavedPlayQueue)
}
