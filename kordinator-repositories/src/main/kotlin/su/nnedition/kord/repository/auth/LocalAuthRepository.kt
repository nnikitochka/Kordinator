package su.nnedition.kord.repository.auth

import java.time.Instant
import su.nnedition.kord.domain.user.LocalUserAccount
import su.nnedition.kord.repository.user.UserTransferStatisticsRepository

interface LocalAuthRepository {
    val players: ClientPlayerRepository
    val sessions: SessionRepository
    val libraries: LibraryAccessRepository
    val transferStatistics: UserTransferStatisticsRepository

    /** Включает аудит в ту же транзакцию; ошибки записи откатывают изменения аккаунта. */
    fun <T> write(action: AccountWriteScope.() -> T): T
    fun <T> serializable(action: AccountWriteScope.() -> T): T
    fun <T> updateIdentity(action: AccountWriteScope.() -> T): T

    fun users(): List<LocalUserAccount>
    fun requiresInitialAdmin(): Boolean
    fun createInitialAdmin(username: String, passwordHash: String, createdAt: Instant): Long
}
