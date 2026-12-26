package su.nnedition.kord.security.local

import java.sql.Connection
import java.sql.SQLException
import java.sql.Timestamp
import java.time.Clock
import javax.sql.DataSource

internal class AccountRegistration(
    private val dataSource: DataSource,
    private val clock: Clock,
) {
    fun createUser(username: String, password: String, role: String, email: String?): Long {
        validateUsername(username)
        validatePassword(password)
        require(role in ALLOWED_ROLES) { "Unsupported account role" }
        val normalizedEmail = normalizeEmail(email)

        dataSource.connection.use { connection ->
            connection.prepareStatement(
                "INSERT INTO local_user (username, password_hash, role, enabled, created_at, email) VALUES (?, ?, ?, TRUE, ?, ?)",
                arrayOf("id"),
            ).use { statement ->
                statement.setString(1, username)
                statement.setString(2, PasswordHash.hash(password))
                statement.setString(3, role)
                statement.setTimestamp(4, Timestamp.from(clock.instant()))
                statement.setString(5, normalizedEmail)
                statement.executeUpdate()
                statement.generatedKeys.use { keys ->
                    check(keys.next()) { "Database did not return a user ID" }
                    return keys.getLong(1)
                }
            }
        }
    }

    fun requiresInitialAdmin(): Boolean = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT completed, (SELECT COUNT(*) FROM local_user) AS user_count FROM initial_setup WHERE id = 1",
        ).use { statement ->
            statement.executeQuery().use { rows ->
                check(rows.next()) { "Initial setup state is missing" }
                !rows.getBoolean("completed") && rows.getLong("user_count") == 0L
            }
        }
    }

    fun createInitialAdmin(username: String, password: String): Long {
        validateUsername(username)
        validatePassword(password)
        val passwordHash = PasswordHash.hash(password)
        return dataSource.connection.use { connection ->
            connection.transactionIsolation = Connection.TRANSACTION_SERIALIZABLE
            connection.autoCommit = false
            try {
                connection.prepareStatement(
                    "UPDATE initial_setup SET completed = TRUE WHERE id = 1 AND completed = FALSE",
                ).use { statement ->
                    check(statement.executeUpdate() == 1) { "Initial administrator has already been created" }
                }
                connection.prepareStatement("SELECT COUNT(*) FROM local_user").use { statement ->
                    statement.executeQuery().use { rows ->
                        check(rows.next() && rows.getLong(1) == 0L) {
                            "Initial administrator can only be created before any user account"
                        }
                    }
                }
                val id = connection.prepareStatement(
                    "INSERT INTO local_user (username, password_hash, role, enabled, created_at, email) VALUES (?, ?, 'ADMIN', TRUE, ?, NULL)",
                    arrayOf("id"),
                ).use { statement ->
                    statement.setString(1, username)
                    statement.setString(2, passwordHash)
                    statement.setTimestamp(3, Timestamp.from(clock.instant()))
                    statement.executeUpdate()
                    statement.generatedKeys.use { keys ->
                        check(keys.next()) { "Database did not return a user ID" }
                        keys.getLong(1)
                    }
                }
                connection.commit()
                id
            } catch (failure: Exception) {
                connection.rollback()
                if (failure is SQLException && failure.sqlState?.startsWith("40") == true) {
                    throw IllegalStateException("Initial administrator setup conflicted with another request", failure)
                }
                throw failure
            }
        }
    }
}
