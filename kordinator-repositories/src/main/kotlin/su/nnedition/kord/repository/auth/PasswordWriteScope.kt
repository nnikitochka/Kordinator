package su.nnedition.kord.repository.auth

import java.time.Instant
import su.nnedition.kord.domain.user.PasswordCredentials
import su.nnedition.kord.domain.user.RecoveryAccount

/** Операции с паролями и восстановлением в текущей транзакции учётной записи. */
interface PasswordWriteScope {
    fun credentials(userId: Long): PasswordCredentials?
    fun update(userId: Long, hash: String, enabledOnly: Boolean): Boolean
    fun recoveryAccount(email: String): RecoveryAccount?
    fun insertRecovery(userId: Long, tokenHash: String, createdAt: Instant, expiresAt: Instant)
    fun lockRecovery(tokenHash: String, now: Instant): Long?
    fun revokeRecovery(userId: Long)
}
