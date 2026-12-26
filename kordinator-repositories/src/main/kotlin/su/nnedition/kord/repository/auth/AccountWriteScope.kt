package su.nnedition.kord.repository.auth

import java.time.Instant
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.domain.user.LocalUserAccount

/** Операции одной транзакции аккаунта. Область и passwords действительны только во время вызова блока. */
interface AccountWriteScope {
    val passwords: PasswordWriteScope

    fun record(event: AuditEvent?)
    fun claimInitialSetup()
    fun insertUser(username: String, passwordHash: String, role: String, email: String?, createdAt: Instant): Long
    fun account(userId: Long, forUpdate: Boolean = false): LocalUserAccount?
    fun hasOtherEnabledAdmin(userId: Long): Boolean
    fun changeEmail(userId: Long, email: String?): Boolean
    fun setEnabled(userId: Long, enabled: Boolean): Boolean
    fun rename(userId: Long, username: String): Boolean
    fun delete(userId: Long)
    fun setRole(userId: Long, role: String)
    fun revokeSessions(userId: Long)
}
