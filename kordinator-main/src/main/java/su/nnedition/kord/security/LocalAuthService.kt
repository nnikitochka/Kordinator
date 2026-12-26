package su.nnedition.kord.security

import java.sql.SQLException
import java.time.Clock
import java.time.Duration
import javax.sql.DataSource
import su.nnedition.kord.dao.user.UserTransferStatisticsDao
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.audit.AuditEventRecorder
import su.nnedition.kord.security.local.AccountAudit
import su.nnedition.kord.security.local.AccountManagement
import su.nnedition.kord.security.local.AccountPasswords
import su.nnedition.kord.security.local.AccountRegistration
import su.nnedition.kord.security.local.LibraryAccess
import su.nnedition.kord.security.local.UserSessions
import su.nnedition.kord.service.UserTransferStatisticsService

/** Owns local password authentication and opaque, revocable bearer sessions. */
class LocalAuthService @JvmOverloads constructor(
    dataSource: DataSource,
    clock: Clock = Clock.systemUTC(),
    sessionDuration: Duration = Duration.ofDays(30),
    auditEventRecorder: AuditEventRecorder? = null,
) {
    val transferStatistics = UserTransferStatisticsService(UserTransferStatisticsDao(dataSource))

    private val audit = AccountAudit(auditEventRecorder)
    private val registration = AccountRegistration(dataSource, clock)
    private val accounts = AccountManagement(dataSource, audit)
    private val passwords = AccountPasswords(dataSource, clock, audit)
    private val sessions = UserSessions(dataSource, clock, sessionDuration)
    private val libraries = LibraryAccess(dataSource)

    fun createUser(username: String, password: String, role: String = "USER", email: String? = null): Long =
        accountWrite { registration.createUser(username, password, role, email) }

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
        accountWrite { accounts.setUserEmail(userId, email) }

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
        accountWrite { accounts.renameUser(userId, username) }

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

    fun setAllowedLibraries(userId: Long, libraryIds: Set<Long>): Boolean =
        libraries.setAllowedLibraries(userId, libraryIds)

    fun allowedLibraries(userId: Long): Set<Long>? =
        libraries.allowedLibraries(userId)

    fun removeLibraryAccess(libraryId: Long): Int =
        libraries.removeLibraryAccess(libraryId)

    fun logout(token: String) =
        sessions.logout(token)

    private inline fun <T> accountWrite(action: () -> T): T = try {
        action()
    } catch (failure: SQLException) {
        if (failure.sqlState?.startsWith("23") == true) throw AccountConflictException(failure)
        throw failure
    }
}

class AccountConflictException(cause: Throwable) : IllegalStateException("Account details conflict", cause)
