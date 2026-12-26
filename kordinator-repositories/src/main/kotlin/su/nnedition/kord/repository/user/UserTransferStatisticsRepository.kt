package su.nnedition.kord.repository.user

import su.nnedition.kord.domain.user.TransferKind
import su.nnedition.kord.domain.user.UserTransferStatistics

/** Доступ к накопленным объёмам передачи медиафайлов по учётным записям. */
interface UserTransferStatisticsRepository {
    fun all(): List<UserTransferStatistics>
    fun increment(userId: Long, kind: TransferKind, bytes: Long): Result<Unit>
}
