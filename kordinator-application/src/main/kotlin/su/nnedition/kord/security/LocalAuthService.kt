package su.nnedition.kord.security

import java.time.Clock
import java.time.Duration
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.repository.auth.LocalAuthRepository
import su.nnedition.kord.domain.user.LocalUserAccount
import su.nnedition.kord.security.local.AccountManagement
import su.nnedition.kord.security.local.AccountPasswords
import su.nnedition.kord.security.local.AccountRegistration
import su.nnedition.kord.security.local.UserSessions
import su.nnedition.kord.service.UserTransferStatisticsService
import su.nnedition.kord.service.playback.PlayerRegistry

/** Управляет локальной аутентификацией по паролю и непрозрачными отзывными bearer-сеансами. */
class LocalAuthService @JvmOverloads constructor(
    dao: LocalAuthRepository,
    clock: Clock = Clock.systemUTC(),
    sessionDuration: Duration = Duration.ofDays(30),
) {
    val players by lazy { PlayerRegistry(dao.players, clock) }
    val transferStatistics = UserTransferStatisticsService(dao.transferStatistics)

    private val registration = AccountRegistration(dao, clock)
    private val accounts = AccountManagement(dao)
    private val passwords = AccountPasswords(dao, clock)
    private val sessions = UserSessions(dao.sessions, clock, sessionDuration)
    private val libraries = dao.libraries

    fun createUser(username: String, password: String, role: String = "USER", email: String? = null): Long =
        registration.createUser(username, password, role, email)

    fun requiresInitialAdmin(): Boolean =
        registration.requiresInitialAdmin()

    @Synchronized
    fun createInitialAdmin(username: String, password: String): Long =
        registration.createInitialAdmin(username, password)

    fun changePassword(userId: Long, currentPassword: String, newPassword: String): Boolean =
        changePassword(userId, currentPassword, newPassword, null)

    fun changePassword(userId: Long, currentPassword: String, newPassword: String, auditEvent: AuditEvent?): Boolean =
        passwords.changePassword(userId, currentPassword, newPassword, auditEvent)

    fun resetPassword(userId: Long, newPassword: String): Boolean =
        resetPassword(userId, newPassword, null)

    fun resetPassword(userId: Long, newPassword: String, auditEvent: AuditEvent?): Boolean =
        passwords.resetPassword(userId, newPassword, auditEvent)

    fun setUserEmail(userId: Long, email: String?): Boolean =
        accounts.setUserEmail(userId, email)

    fun createPasswordRecovery(email: String, lifetime: Duration = Duration.ofMinutes(30)): PasswordRecoveryDelivery? =
        passwords.createPasswordRecovery(email, lifetime)

    fun resetPasswordWithRecoveryToken(token: String, newPassword: String): Boolean =
        resetPasswordWithRecoveryToken(token, newPassword, null)

    fun resetPasswordWithRecoveryToken(token: String, newPassword: String, auditEvent: AuditEvent?): Boolean =
        passwords.resetPasswordWithRecoveryToken(token, newPassword, auditEvent)

    fun setUserEnabled(userId: Long, enabled: Boolean): Boolean =
        setUserEnabled(userId, enabled, null)

    fun setUserEnabled(userId: Long, enabled: Boolean, auditEvent: AuditEvent?): Boolean =
        accounts.setUserEnabled(userId, enabled, auditEvent)

    fun users(): List<LocalUserAccount> =
        accounts.users()

    fun renameUser(userId: Long, username: String): Boolean =
        accounts.renameUser(userId, username)

    fun deleteUser(userId: Long): Boolean =
        deleteUser(userId, null)

    fun deleteUser(userId: Long, auditEvent: AuditEvent?): Boolean =
        accounts.deleteUser(userId, auditEvent)

    fun setUserRole(userId: Long, role: String): Boolean =
        setUserRole(userId, role, null)

    fun setUserRole(userId: Long, role: String, auditEvent: AuditEvent?): Boolean =
        accounts.setUserRole(userId, role, auditEvent)

    fun login(username: String, password: String): LocalSessionToken? =
        sessions.login(username, password)

    fun authenticate(token: String): LocalUserPrincipal? =
        sessions.authenticate(token)

    fun setAllowedLibraries(userId: Long, libraryIds: Set<Long>): Boolean {
        require(libraryIds.all { it >= 0 }) { "Library IDs must be non-negative" }
        return libraries.replace(userId, libraryIds)
    }

    fun allowedLibraries(userId: Long): Set<Long>? =
        libraries.allowedLibraries(userId)

    fun removeLibraryAccess(libraryId: Long): Int {
        require(libraryId >= 0) { "Library ID must be non-negative" }
        return libraries.remove(libraryId)
    }

    fun logout(token: String) =
        sessions.logout(token)
}
