package su.nnedition.kord.service

import org.slf4j.LoggerFactory
import su.nnedition.kord.repository.user.UserTransferStatisticsRepository
import su.nnedition.kord.domain.user.TransferKind
import su.nnedition.kord.domain.user.UserTransferStatistics

/** Накопленные объёмы передачи медиаданных в байтах для локальных аккаунтов. */
class UserTransferStatisticsService(private val statistics: UserTransferStatisticsRepository) {
    fun all(): List<UserTransferStatistics> = statistics.all()

    /** Учитывает уже переданные байты; ошибки записи статистики не должны прерывать передачу медиаданных. */
    fun record(userId: Long, kind: TransferKind, bytes: Long) {
        if (bytes <= 0) return
        statistics.increment(userId, kind, bytes).onFailure { failure ->
            log.warn("Failed to record user transfer statistics for account {}", userId, failure)
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(UserTransferStatisticsService::class.java)
    }
}
