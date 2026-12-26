package su.nnedition.kord.security.local

import java.sql.Timestamp
import java.time.Clock
import java.time.Duration
import javax.sql.DataSource
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.security.PasswordRecoveryDelivery

internal class AccountPasswords(
    private val dataSource: DataSource,
    private val clock: Clock,
    private val audit: AccountAudit,
) {
    fun changePassword(userId: Long, currentPassword: String, newPassword: String, auditEvent: AuditEvent?): Boolean {
        validatePassword(newPassword)
        dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                val account = connection.prepareStatement(
                    "SELECT username, password_hash FROM local_user WHERE id = ? AND enabled = TRUE",
                ).use { statement ->
                    statement.setLong(1, userId)
                    statement.executeQuery().use { rows -> if (rows.next()) rows.getString("username") to rows.getString("password_hash") else null }
                }
                if (account == null || !PasswordHash.verify(currentPassword, account.second)) {
                    connection.rollback()
                    return false
                }

                connection.prepareStatement("UPDATE local_user SET password_hash = ? WHERE id = ?").use { statement ->
                    statement.setString(1, PasswordHash.hash(newPassword))
                    statement.setLong(2, userId)
                    check(statement.executeUpdate() == 1) { "Account disappeared during password update" }
                }
                connection.prepareStatement("DELETE FROM user_session WHERE user_id = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.executeUpdate()
                }
                connection.prepareStatement("DELETE FROM password_recovery_token WHERE user_id = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.executeUpdate()
                }
                audit.record(connection, auditEvent, userId, account.first)
                connection.commit()
                return true
            } catch (failure: Throwable) {
                connection.rollback()
                throw failure
            }
        }
    }

    /** Resets a user's password administratively and revokes every existing session. */
    fun resetPassword(userId: Long, newPassword: String, auditEvent: AuditEvent?): Boolean {
        validatePassword(newPassword)
        dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                val username = connection.prepareStatement("SELECT username FROM local_user WHERE id = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.executeQuery().use { rows -> if (rows.next()) rows.getString(1) else null }
                } ?: run { connection.rollback(); return false }
                val updated = connection.prepareStatement(
                    "UPDATE local_user SET password_hash = ? WHERE id = ?",
                ).use { statement ->
                    statement.setString(1, PasswordHash.hash(newPassword))
                    statement.setLong(2, userId)
                    statement.executeUpdate()
                }
                if (updated == 0) {
                    connection.rollback()
                    return false
                }
                connection.prepareStatement("DELETE FROM user_session WHERE user_id = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.executeUpdate()
                }
                connection.prepareStatement("DELETE FROM password_recovery_token WHERE user_id = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.executeUpdate()
                }
                audit.record(connection, auditEvent, userId, username)
                connection.commit()
                return true
            } catch (failure: Throwable) {
                connection.rollback()
                throw failure
            }
        }
    }

    /** Issues a short-lived opaque recovery token. The caller must deliver it out of band. */
    fun createPasswordRecovery(email: String, lifetime: Duration): PasswordRecoveryDelivery? {
        val normalized = normalizeEmail(email) ?: return null
        require(!lifetime.isNegative && !lifetime.isZero) { "Recovery token lifetime must be positive" }
        val token = OpaqueToken.issue()
        val now = clock.instant()
        return dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                val account = connection.prepareStatement(
                    "SELECT id, username FROM local_user WHERE LOWER(email) = LOWER(?) AND enabled = TRUE",
                ).use { statement ->
                    statement.setString(1, normalized)
                    statement.executeQuery().use { rows ->
                        if (rows.next()) rows.getLong("id") to rows.getString("username") else null
                    }
                }
                if (account == null) {
                    connection.rollback()
                    return null
                }
                connection.prepareStatement("DELETE FROM password_recovery_token WHERE user_id = ?").use { statement ->
                    statement.setLong(1, account.first)
                    statement.executeUpdate()
                }
                connection.prepareStatement(
                    "INSERT INTO password_recovery_token (token_hash, user_id, created_at, expires_at) VALUES (?, ?, ?, ?)",
                ).use { statement ->
                    statement.setString(1, OpaqueToken.hash(token))
                    statement.setLong(2, account.first)
                    statement.setTimestamp(3, Timestamp.from(now))
                    statement.setTimestamp(4, Timestamp.from(now.plus(lifetime)))
                    statement.executeUpdate()
                }
                connection.commit()
                PasswordRecoveryDelivery(account.second, normalized, token)
            } catch (failure: Throwable) {
                connection.rollback()
                throw failure
            } finally {
                connection.autoCommit = true
            }
        }
    }

    /** Consumes a recovery token and changes the password and sessions in one transaction. */
    fun resetPasswordWithRecoveryToken(token: String, newPassword: String, auditEvent: AuditEvent?): Boolean {
        validatePassword(newPassword)
        if (!OpaqueToken.isValid(token)) return false
        dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                val userId = connection.prepareStatement(
                    "SELECT user_id FROM password_recovery_token WHERE token_hash = ? AND expires_at > ? FOR UPDATE",
                ).use { statement ->
                    statement.setString(1, OpaqueToken.hash(token))
                    statement.setTimestamp(2, Timestamp.from(clock.instant()))
                    statement.executeQuery().use { rows -> if (rows.next()) rows.getLong(1) else null }
                }
                if (userId == null) {
                    connection.rollback()
                    return false
                }
                val username = connection.prepareStatement("SELECT username FROM local_user WHERE id = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.executeQuery().use { rows -> if (rows.next()) rows.getString(1) else null }
                }
                connection.prepareStatement("UPDATE local_user SET password_hash = ? WHERE id = ? AND enabled = TRUE").use { statement ->
                    statement.setString(1, PasswordHash.hash(newPassword))
                    statement.setLong(2, userId)
                    if (statement.executeUpdate() != 1) {
                        connection.rollback()
                        return false
                    }
                }
                connection.prepareStatement("DELETE FROM password_recovery_token WHERE user_id = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.executeUpdate()
                }
                connection.prepareStatement("DELETE FROM user_session WHERE user_id = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.executeUpdate()
                }
                audit.record(connection, auditEvent, userId, username)
                connection.commit()
                return true
            } catch (failure: Throwable) {
                connection.rollback()
                throw failure
            } finally {
                connection.autoCommit = true
            }
        }
    }
}
