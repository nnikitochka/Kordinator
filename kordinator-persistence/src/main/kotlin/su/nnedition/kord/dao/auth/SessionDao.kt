package su.nnedition.kord.dao.auth

import su.nnedition.kord.domain.user.LoginAccount
import su.nnedition.kord.domain.user.SessionAccount
import su.nnedition.kord.repository.auth.SessionRepository
import java.sql.Timestamp
import java.time.Instant
import javax.sql.DataSource

internal class SessionDao(private val source: DataSource) : SessionRepository {

    override fun loginAccount(username: String): LoginAccount? = source.connection.use { connection ->
        connection.prepareStatement("SELECT id, password_hash, enabled FROM local_user WHERE username = ?").use { statement ->
            statement.setString(1, username)
            statement.executeQuery().use { rows ->
                if (!rows.next()) return null
                LoginAccount(rows.getLong("id"), rows.getString("password_hash"), rows.getBoolean("enabled"))
            }
        }
    }

    override fun insert(userId: Long, tokenHash: String, createdAt: Instant, expiresAt: Instant) {
        source.connection.use { connection ->
            connection.prepareStatement(
                "INSERT INTO user_session (token_hash, user_id, created_at, expires_at) VALUES (?, ?, ?, ?)",
            ).use { statement ->
                statement.setString(1, tokenHash)
                statement.setLong(2, userId)
                statement.setTimestamp(3, Timestamp.from(createdAt))
                statement.setTimestamp(4, Timestamp.from(expiresAt))
                statement.executeUpdate()
            }
        }
    }

    override fun findActive(tokenHash: String, now: Instant): SessionAccount? = source.connection.use { connection ->
        connection.prepareStatement(
            "SELECT u.id, u.username, u.role FROM user_session s " +
                "JOIN local_user u ON u.id = s.user_id " +
                "WHERE s.token_hash = ? AND s.expires_at > ? AND u.enabled = TRUE",
        ).use { statement ->
            statement.setString(1, tokenHash)
            statement.setTimestamp(2, Timestamp.from(now))
            statement.executeQuery().use { rows ->
                if (!rows.next()) return null
                val id = rows.getLong("id")
                SessionAccount(id, rows.getString("username"), rows.getString("role"), connection.libraryIds(id))
            }
        }
    }

    override fun delete(tokenHash: String) {
        source.connection.use { connection ->
            connection.prepareStatement("DELETE FROM user_session WHERE token_hash = ?").use { statement ->
                statement.setString(1, tokenHash)
                statement.executeUpdate()
            }
        }
    }
}
