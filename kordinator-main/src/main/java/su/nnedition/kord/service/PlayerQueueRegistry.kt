package su.nnedition.kord.service

import su.nnedition.kord.dao.PlayerDaoPlayQueueFactory
import su.nnedition.kord.domain.PlayQueue
import su.nnedition.kord.domain.Player

/** Владеет текущими очередями проигрывателей в пределах одной среды выполнения. */
class PlayerQueueRegistry(private val factory: PlayerDaoPlayQueueFactory) {
    private val queues = HashMap<Int, PlayQueue>()

    @Synchronized
    fun attach(player: Player): Player {
        val id = requireNotNull(player.id)
        player.playQueue = queues.getOrPut(id) { factory.createPlayQueue() }
        return player
    }

    @Synchronized
    fun remove(id: Int) {
        queues.remove(id)
    }

    @Synchronized
    fun clear() {
        queues.clear()
    }
}
