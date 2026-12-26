package su.nnedition.kord.dao.auth

import su.nnedition.kord.dao.AccountWorkScope
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.dao.audit.TransactionalAuditRecorder
import su.nnedition.kord.domain.user.LocalUserAccount
import su.nnedition.kord.repository.auth.AccountWriteScope
import su.nnedition.kord.repository.auth.PasswordWriteScope

internal fun ResultSet.account() = LocalUserAccount(
    getLong("id"), getString("username"), getString("role"), getBoolean("enabled"), getString("email"),
)

/** Все операции, включая запись аудита, выполняются в одной транзакции учётной записи. */
internal class AccountTransaction(
    private val scope: AccountWorkScope,
    private val audit: TransactionalAuditRecorder?,
) : AccountWriteScope {
    private val connection get() = scope.connection
    override val passwords: PasswordWriteScope = PasswordQueries(scope)

    override fun record(event: AuditEvent?) {
        val activeConnection = connection
        if (event != null) audit?.record(activeConnection, event)
    }

    override fun claimInitialSetup() {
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
    }

    override fun insertUser(username: String, passwordHash: String, role: String, email: String?, createdAt: Instant): Long =
        connection.prepareStatement(
            "INSERT INTO local_user (username, password_hash, role, enabled, created_at, email) VALUES (?, ?, ?, TRUE, ?, ?)",
            arrayOf("id"),
        ).use { statement ->
            statement.setString(1, username)
            statement.setString(2, passwordHash)
            statement.setString(3, role)
            statement.setTimestamp(4, Timestamp.from(createdAt))
            statement.setString(5, email)
            statement.executeUpdate()
            statement.generatedKeys.use { keys ->
                check(keys.next()) { "Database did not return a user ID" }
                keys.getLong(1)
            }
        }

    override fun account(userId: Long, forUpdate: Boolean): LocalUserAccount? {
        val sql = "SELECT id, username, role, enabled, email FROM local_user WHERE id = ?"
        return connection.prepareStatement(if (forUpdate) "$sql FOR UPDATE" else sql).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows -> if (rows.next()) rows.account() else null }
        }
    }

    override fun hasOtherEnabledAdmin(userId: Long): Boolean = connection.prepareStatement(
        "SELECT 1 FROM local_user WHERE role = 'ADMIN' AND enabled = TRUE AND id <> ?",
    ).use { statement ->
        statement.setLong(1, userId)
        statement.executeQuery().use { it.next() }
    }

    override fun changeEmail(userId: Long, email: String?): Boolean =
        connection.prepareStatement("UPDATE local_user SET email = ? WHERE id = ?").use { statement ->
            statement.setString(1, email)
            statement.setLong(2, userId)
            statement.executeUpdate() == 1
        }

    override fun setEnabled(userId: Long, enabled: Boolean): Boolean =
        connection.prepareStatement("UPDATE local_user SET enabled = ? WHERE id = ?").use { statement ->
            statement.setBoolean(1, enabled)
            statement.setLong(2, userId)
            statement.executeUpdate() == 1
        }

    override fun rename(userId: Long, username: String): Boolean =
        connection.prepareStatement("UPDATE local_user SET username = ? WHERE id = ?").use { statement ->
            statement.setString(1, username)
            statement.setLong(2, userId)
            statement.executeUpdate() == 1
        }

    override fun delete(userId: Long) {
        connection.prepareStatement("DELETE FROM local_user WHERE id = ?").use { statement ->
            statement.setLong(1, userId)
            check(statement.executeUpdate() == 1) { "Account disappeared during deletion" }
        }
    }

    override fun setRole(userId: Long, role: String) {
        connection.prepareStatement("UPDATE local_user SET role = ? WHERE id = ?").use { statement ->
            statement.setString(1, role)
            statement.setLong(2, userId)
            check(statement.executeUpdate() == 1) { "Account disappeared during role update" }
        }
    }

    override fun revokeSessions(userId: Long) {
        connection.prepareStatement("DELETE FROM user_session WHERE user_id = ?").use { statement ->
            statement.setLong(1, userId)
            statement.executeUpdate()
        }
    }
}
