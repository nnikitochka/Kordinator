package su.nnedition.kord.dao.auth

import java.sql.Connection
import java.sql.Timestamp
import java.time.Instant

internal class PasswordQueries(private val connection: Connection) {
    data class Credentials(val username: String, val hash: String)
    data class RecoveryAccount(val id: Long, val username: String)

    fun credentials(userId: Long): Credentials? = connection.prepareStatement(
        "SELECT username, password_hash FROM local_user WHERE id = ? AND enabled = TRUE",
    ).use { statement ->
        statement.setLong(1, userId)
        statement.executeQuery().use { rows ->
            if (rows.next()) Credentials(rows.getString("username"), rows.getString("password_hash")) else null
        }
    }

    fun update(userId: Long, hash: String, enabledOnly: Boolean): Boolean {
        val sql = "UPDATE local_user SET password_hash = ? WHERE id = ?"
        return connection.prepareStatement(if (enabledOnly) "$sql AND enabled = TRUE" else sql).use { statement ->
            statement.setString(1, hash)
            statement.setLong(2, userId)
            statement.executeUpdate() == 1
        }
    }

    fun recoveryAccount(email: String): RecoveryAccount? = connection.prepareStatement(
        "SELECT id, username FROM local_user WHERE LOWER(email) = LOWER(?) AND enabled = TRUE",
    ).use { statement ->
        statement.setString(1, email)
        statement.executeQuery().use { rows ->
            if (rows.next()) RecoveryAccount(rows.getLong("id"), rows.getString("username")) else null
        }
    }

    fun insertRecovery(userId: Long, tokenHash: String, createdAt: Instant, expiresAt: Instant) {
        connection.prepareStatement(
            "INSERT INTO password_recovery_token (token_hash, user_id, created_at, expires_at) VALUES (?, ?, ?, ?)",
        ).use { statement ->
            statement.setString(1, tokenHash)
            statement.setLong(2, userId)
            statement.setTimestamp(3, Timestamp.from(createdAt))
            statement.setTimestamp(4, Timestamp.from(expiresAt))
            statement.executeUpdate()
        }
    }

    fun lockRecovery(tokenHash: String, now: Instant): Long? = connection.prepareStatement(
        "SELECT user_id FROM password_recovery_token WHERE token_hash = ? AND expires_at > ? FOR UPDATE",
    ).use { statement ->
        statement.setString(1, tokenHash)
        statement.setTimestamp(2, Timestamp.from(now))
        statement.executeQuery().use { rows -> if (rows.next()) rows.getLong(1) else null }
    }

    fun revokeRecovery(userId: Long) {
        connection.prepareStatement("DELETE FROM password_recovery_token WHERE user_id = ?").use { statement ->
            statement.setLong(1, userId)
            statement.executeUpdate()
        }
    }
}
