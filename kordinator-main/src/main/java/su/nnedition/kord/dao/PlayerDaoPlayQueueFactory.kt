package su.nnedition.kord.dao

import su.nnedition.kord.domain.PlayQueue

fun interface PlayerDaoPlayQueueFactory {
    fun createPlayQueue(): PlayQueue
}
