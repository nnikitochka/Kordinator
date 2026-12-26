package su.nnedition.kord.security.local

import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.repository.auth.AccountWriteScope
import su.nnedition.kord.repository.auth.LocalAuthRepository
import su.nnedition.kord.domain.user.LocalUserAccount
import su.nnedition.kord.security.LastEnabledAdministratorException

internal class AccountManagement(private val accounts: LocalAuthRepository) {
    fun setUserEmail(userId: Long, email: String?): Boolean {
        val normalized = normalizeEmail(email)
        return accounts.updateIdentity {
            if (!changeEmail(userId, normalized)) return@updateIdentity false
            passwords.revokeRecovery(userId)
            true
        }
    }

    fun setUserEnabled(userId: Long, enabled: Boolean, auditEvent: AuditEvent?): Boolean = accounts.write {
        val user = account(userId, forUpdate = true) ?: return@write false
        if (!setEnabled(userId, enabled)) return@write false
        if (!enabled) {
            revokeSessions(userId)
            passwords.revokeRecovery(userId)
        }
        if (user.enabled != enabled) {
            record(auditEvent?.forAccount(userId, user.username, "previousEnabled" to user.enabled.toString()))
        }
        true
    }

    fun users(): List<LocalUserAccount> = accounts.users()

    /** Переименовывает учётную запись без отзыва сеансов, привязанных к её ID. */
    fun renameUser(userId: Long, username: String): Boolean {
        validateUsername(username)
        return accounts.updateIdentity {
            val user = account(userId) ?: return@updateIdentity false
            user.username == username || rename(userId, username)
        }
    }

    fun deleteUser(userId: Long, auditEvent: AuditEvent?): Boolean = accounts.serializable {
        val user = account(userId) ?: return@serializable false
        requireRemovableAdmin(user)
        delete(userId)
        record(auditEvent?.forAccount(userId, user.username))
        true
    }

    fun setUserRole(userId: Long, role: String, auditEvent: AuditEvent?): Boolean {
        require(role in ALLOWED_ROLES) { "Unsupported account role" }
        return accounts.serializable {
            val user = account(userId) ?: return@serializable false
            if (user.role == role) return@serializable true
            if (role != "ADMIN") requireRemovableAdmin(user)
            setRole(userId, role)
            revokeSessions(userId)
            record(auditEvent?.forAccount(userId, user.username, "previousRole" to user.role))
            true
        }
    }

    private fun AccountWriteScope.requireRemovableAdmin(user: LocalUserAccount) {
        if (user.role == "ADMIN" && user.enabled && !hasOtherEnabledAdmin(user.id)) {
            throw LastEnabledAdministratorException()
        }
    }
}
