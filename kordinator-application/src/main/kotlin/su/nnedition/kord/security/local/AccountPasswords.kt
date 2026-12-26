package su.nnedition.kord.security.local

import java.time.Clock
import java.time.Duration
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.repository.auth.AccountWriteScope
import su.nnedition.kord.repository.auth.LocalAuthRepository
import su.nnedition.kord.security.PasswordRecoveryDelivery

internal class AccountPasswords(
    private val accounts: LocalAuthRepository,
    private val clock: Clock,
) {
    fun changePassword(userId: Long, currentPassword: String, newPassword: String, auditEvent: AuditEvent?): Boolean {
        validatePassword(newPassword)
        return accounts.write {
            val user = passwords.credentials(userId) ?: return@write false
            if (!PasswordHash.verify(currentPassword, user.hash)) return@write false
            check(replacePassword(userId, user.username, newPassword, auditEvent)) {
                "Account disappeared during password update"
            }
            true
        }
    }

    fun resetPassword(userId: Long, newPassword: String, auditEvent: AuditEvent?): Boolean {
        validatePassword(newPassword)
        return accounts.write {
            val user = account(userId) ?: return@write false
            replacePassword(userId, user.username, newPassword, auditEvent)
        }
    }

    fun createPasswordRecovery(email: String, lifetime: Duration): PasswordRecoveryDelivery? {
        val normalized = normalizeEmail(email) ?: return null
        require(!lifetime.isNegative && !lifetime.isZero) { "Recovery token lifetime must be positive" }
        val token = OpaqueToken.issue()
        val now = clock.instant()
        return accounts.write {
            val user = passwords.recoveryAccount(normalized) ?: return@write null
            passwords.revokeRecovery(user.id)
            passwords.insertRecovery(user.id, OpaqueToken.hash(token), now, now.plus(lifetime))
            PasswordRecoveryDelivery(user.username, normalized, token)
        }
    }

    fun resetPasswordWithRecoveryToken(token: String, newPassword: String, auditEvent: AuditEvent?): Boolean {
        validatePassword(newPassword)
        if (!OpaqueToken.isValid(token)) return false
        return accounts.write {
            val userId = passwords.lockRecovery(OpaqueToken.hash(token), clock.instant()) ?: return@write false
            val user = account(userId) ?: return@write false
            replacePassword(userId, user.username, newPassword, auditEvent, enabledOnly = true)
        }
    }

    private fun AccountWriteScope.replacePassword(
        userId: Long,
        username: String,
        newPassword: String,
        auditEvent: AuditEvent?,
        enabledOnly: Boolean = false,
    ): Boolean {
        if (!passwords.update(userId, PasswordHash.hash(newPassword), enabledOnly)) return false
        revokeSessions(userId)
        passwords.revokeRecovery(userId)
        record(auditEvent?.forAccount(userId, username))
        return true
    }
}
