package su.nnedition.kord.domain.playback

import su.nnedition.kord.domain.PlayQueue

fun interface PlayerQueueFactory {
    fun createPlayQueue(): PlayQueue
}
