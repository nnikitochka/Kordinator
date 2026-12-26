package su.nnedition.kord.service

import su.nnedition.kord.repository.playback.SavedPlayQueueRepository
import su.nnedition.kord.domain.playback.SavedPlayQueue

/** Сохраняет восстанавливаемую очередь воспроизведения пользователя независимо от подключения активного проигрывателя. */
class SavedPlayQueueService(
    private val queues: SavedPlayQueueRepository,
    private val mediaCatalog: MediaCatalogService,
) {
    fun get(userId: Long): SavedPlayQueue = queues.get(userId)

    fun save(
        userId: Long,
        trackIds: List<Long>,
        currentTrackId: Long?,
        positionMillis: Long,
        accessibleLibraryIds: Set<Long>? = null,
    ): SavedPlayQueue {
        require(trackIds.size <= MAX_TRACKS) { "Queue contains too many tracks" }
        require(trackIds.all { it >= 0 }) { "Track IDs must be non-negative" }
        require(positionMillis >= 0) { "Playback position must be non-negative" }
        require(currentTrackId == null || currentTrackId >= 0) { "Current track ID must be non-negative" }
        require(currentTrackId == null || currentTrackId in trackIds) { "Current track must be present in the queue" }
        val uniqueTrackIds = trackIds.distinct()
        val availableTrackIds = mediaCatalog.tracksByCoreIds(uniqueTrackIds, accessibleLibraryIds).map { it.id }.toSet()
        require(availableTrackIds.size == uniqueTrackIds.size) { "Track does not exist or is not accessible" }
        return queues.save(userId, trackIds, currentTrackId, positionMillis)
    }

    fun clear(userId: Long) = queues.clear(userId)

    private companion object {
        const val MAX_TRACKS = 5_000
    }
}
