package su.nnedition.kord.security.local

import java.sql.Connection
import javax.sql.DataSource
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.security.LastEnabledAdministratorException
import su.nnedition.kord.security.LocalUserAccount

internal class AccountManagement(
    private val dataSource: DataSource,
    private val audit: AccountAudit,
) {
    fun setUserEmail(userId: Long, email: String?): Boolean {
        val normalized = normalizeEmail(email)
        return dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                val updated = connection.prepareStatement("UPDATE local_user SET email = ? WHERE id = ?").use { statement ->
                    statement.setString(1, normalized)
                    statement.setLong(2, userId)
                    statement.executeUpdate() == 1
                }
                if (updated) {
                    connection.prepareStatement("DELETE FROM password_recovery_token WHERE user_id = ?").use { statement ->
                        statement.setLong(1, userId)
                        statement.executeUpdate()
                    }
                }
                connection.commit()
                updated
            } catch (failure: Throwable) {
                connection.rollback()
                throw failure
            } finally {
                connection.autoCommit = true
            }
        }
    }

    fun setUserEnabled(userId: Long, enabled: Boolean, auditEvent: AuditEvent?): Boolean {
        dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                val account = connection.prepareStatement("SELECT username, enabled FROM local_user WHERE id = ? FOR UPDATE").use { statement ->
                    statement.setLong(1, userId)
                    statement.executeQuery().use { rows -> if (rows.next()) rows.getString("username") to rows.getBoolean("enabled") else null }
                } ?: run { connection.rollback(); return false }
                val updated = connection.prepareStatement("UPDATE local_user SET enabled = ? WHERE id = ?").use { statement ->
                    statement.setBoolean(1, enabled)
                    statement.setLong(2, userId)
                    statement.executeUpdate()
                }
                if (updated == 0) {
                    connection.rollback()
                    return false
                }
                if (!enabled) {
                    connection.prepareStatement("DELETE FROM user_session WHERE user_id = ?").use { statement ->
                        statement.setLong(1, userId)
                        statement.executeUpdate()
                    }
                    connection.prepareStatement("DELETE FROM password_recovery_token WHERE user_id = ?").use { statement ->
                        statement.setLong(1, userId)
                        statement.executeUpdate()
                    }
                }
                if (account.second != enabled) {
                    audit.record(connection, auditEvent?.let { it.copy(details = it.details + mapOf("previousEnabled" to account.second.toString())) }, userId, account.first)
                }
                connection.commit()
                return true
            } catch (failure: Throwable) {
                connection.rollback()
                throw failure
            }
        }
    }

    fun users(): List<LocalUserAccount> = dataSource.connection.use { connection ->
        connection.prepareStatement("SELECT id, username, role, enabled, email FROM local_user ORDER BY username").use { statement ->
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) {
                        add(
                            LocalUserAccount(
                                rows.getLong("id"),
                                rows.getString("username"),
                                rows.getString("role"),
                                rows.getBoolean("enabled"),
                                rows.getString("email"),
                            ),
                        )
                    }
                }
            }
        }
    }

    /** Renames an account without revoking its ID-bound sessions. */
    fun renameUser(userId: Long, username: String): Boolean {
        validateUsername(username)
        dataSource.connection.use { connection ->
            val currentUsername = connection.prepareStatement("SELECT username FROM local_user WHERE id = ?").use { statement ->
                statement.setLong(1, userId)
                statement.executeQuery().use { rows -> if (rows.next()) rows.getString(1) else null }
            } ?: return false
            if (currentUsername == username) return true
            return connection.prepareStatement("UPDATE local_user SET username = ? WHERE id = ?").use { statement ->
                statement.setString(1, username)
                statement.setLong(2, userId)
                statement.executeUpdate() == 1
            }
        }
    }

    /** Deletes an account and all account-owned rows covered by database cascades. */
    fun deleteUser(userId: Long, auditEvent: AuditEvent?): Boolean {
        dataSource.connection.use { connection ->
            val previousAutoCommit = connection.autoCommit
            val previousIsolation = connection.transactionIsolation
            connection.transactionIsolation = Connection.TRANSACTION_SERIALIZABLE
            connection.autoCommit = false
            try {
                val user = connection.prepareStatement("SELECT username, role, enabled FROM local_user WHERE id = ?").use { statement ->
                    statement.setLong(1, userId)
                    statement.executeQuery().use { rows ->
                        if (rows.next()) Triple(rows.getString("username"), rows.getString("role"), rows.getBoolean("enabled")) else null
                    }
                }
                if (user == null) {
                    connection.rollback()
                    return false
                }
                if (user.second == "ADMIN" && user.third) {
                    requireAnotherEnabledAdmin(connection, userId)
                }
                connection.prepareStatement("DELETE FROM local_user WHERE id = ?").use { statement ->
                    statement.setLong(1, userId)
                    check(statement.executeUpdate() == 1) { "Account disappeared during deletion" }
                }
                audit.record(connection, auditEvent, userId, user.first)
                connection.commit()
                return true
            } catch (failure: Throwable) {
                connection.rollback()
                throw failure
            } finally {
                connection.autoCommit = previousAutoCommit
                connection.transactionIsolation = previousIsolation
            }
        }
    }

    /** Updates a role and revokes sessions so the new authorization applies immediately. */
    fun setUserRole(userId: Long, role: String, auditEvent: AuditEvent?): Boolean {
        require(role in ALLOWED_ROLES) { "Unsupported account role" }
        dataSource.connection.use { connection ->
            val previousAutoCommit = connection.autoCommit
            val previousIsolation = connection.transactionIsolation
            connection.transactionIsolation = Connection.TRANSACTION_SERIALIZABLE
            connection.autoCommit = false
            try {
                val user = connection.prepareStatement(
                    "SELECT username, role, enabled FROM local_user WHERE id = ?",
                ).use { statement ->
                    statement.setLong(1, userId)
                    statement.executeQuery().use { rows ->
                        if (rows.next()) Triple(rows.getString("username"), rows.getString("role"), rows.getBoolean("enabled")) else null
                    }
                }
                if (user == null) {
                    connection.rollback()
                    return false
                }
                if (user.second == "ADMIN" && user.third && role != "ADMIN") {
                    requireAnotherEnabledAdmin(connection, userId)
                }
                if (user.second != role) {
                    connection.prepareStatement("UPDATE local_user SET role = ? WHERE id = ?").use { statement ->
                        statement.setString(1, role)
                        statement.setLong(2, userId)
                        check(statement.executeUpdate() == 1) { "Account disappeared during role update" }
                    }
                    connection.prepareStatement("DELETE FROM user_session WHERE user_id = ?").use { statement ->
                        statement.setLong(1, userId)
                        statement.executeUpdate()
                    }
                    audit.record(connection, auditEvent?.let { it.copy(details = it.details + mapOf("previousRole" to user.second)) }, userId, user.first)
                }
                connection.commit()
                return true
            } catch (failure: Throwable) {
                connection.rollback()
                throw failure
            } finally {
                connection.autoCommit = previousAutoCommit
                connection.transactionIsolation = previousIsolation
            }
        }
    }

    private fun requireAnotherEnabledAdmin(connection: Connection, userId: Long) {
        val otherEnabledAdmins = connection.prepareStatement(
            "SELECT COUNT(*) FROM local_user WHERE role = 'ADMIN' AND enabled = TRUE AND id <> ?",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows -> rows.next(); rows.getLong(1) }
        }
        if (otherEnabledAdmins == 0L) throw LastEnabledAdministratorException()
    }
}
