package su.nnedition.kord.service

import org.slf4j.LoggerFactory
import su.nnedition.kord.dao.user.UserTransferStatisticsDao
import su.nnedition.kord.domain.user.TransferKind
import su.nnedition.kord.domain.user.UserTransferStatistics

/** Accumulated media transfer bytes for local accounts. */
class UserTransferStatisticsService(private val statistics: UserTransferStatisticsDao) {
    fun all(): List<UserTransferStatistics> = statistics.all()

    /** Counts bytes already transferred; failures to save statistics must not interrupt media delivery. */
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
