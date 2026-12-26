package su.nnedition.kord.security.local

import java.sql.Timestamp
import java.time.Clock
import java.time.Duration
import javax.sql.DataSource
import su.nnedition.kord.security.LocalSessionToken
import su.nnedition.kord.security.LocalUserPrincipal

internal class UserSessions(
    private val dataSource: DataSource,
    private val clock: Clock,
    private val sessionDuration: Duration,
) {
    private val dummyPasswordHash: String by lazy { PasswordHash.hash("constant-time-login-dummy-password") }

    fun login(username: String, password: String): LocalSessionToken? {
        val user = dataSource.connection.use { connection ->
            connection.prepareStatement(
                "SELECT id, username, password_hash, role, enabled FROM local_user WHERE username = ?",
            ).use { statement ->
                statement.setString(1, username)
                statement.executeQuery().use { rows ->
                    if (!rows.next()) {
                        StoredUser(0L, "", dummyPasswordHash, "USER", false)
                    } else {
                        StoredUser(
                            rows.getLong("id"),
                            rows.getString("username"),
                            rows.getString("password_hash"),
                            rows.getString("role"),
                            rows.getBoolean("enabled"),
                        )
                    }
                }
            }
        }
        val passwordMatches = PasswordHash.verify(password, user.passwordHash)
        if (!user.enabled || !passwordMatches) return null

        val token = OpaqueToken.issue()
        val expiresAt = clock.instant().plus(sessionDuration)
        dataSource.connection.use { connection ->
            connection.prepareStatement(
                "INSERT INTO user_session (token_hash, user_id, created_at, expires_at) VALUES (?, ?, ?, ?)",
            ).use { statement ->
                statement.setString(1, OpaqueToken.hash(token))
                statement.setLong(2, user.id)
                statement.setTimestamp(3, Timestamp.from(clock.instant()))
                statement.setTimestamp(4, Timestamp.from(expiresAt))
                statement.executeUpdate()
            }
        }
        return LocalSessionToken(token, expiresAt)
    }

    fun authenticate(token: String): LocalUserPrincipal? {
        if (!OpaqueToken.isValid(token)) return null
        return dataSource.connection.use { connection ->
            connection.prepareStatement(
                "SELECT u.id, u.username, u.role FROM user_session s " +
                    "JOIN local_user u ON u.id = s.user_id " +
                    "WHERE s.token_hash = ? AND s.expires_at > ? AND u.enabled = TRUE",
            ).use { statement ->
                statement.setString(1, OpaqueToken.hash(token))
                statement.setTimestamp(2, Timestamp.from(clock.instant()))
                statement.executeQuery().use { rows ->
                    if (rows.next()) Triple(rows.getLong("id"), rows.getString("username"), rows.getString("role")) else null
                }?.let { (userId, username, role) ->
                    val allowedLibraries = connection.prepareStatement(
                        "SELECT library_id FROM local_user_library WHERE user_id = ?",
                    ).use { accessStatement ->
                        accessStatement.setLong(1, userId)
                        accessStatement.executeQuery().use { accessRows ->
                            buildSet { while (accessRows.next()) add(accessRows.getLong("library_id")) }
                        }
                    }
                    LocalUserPrincipal(userId, username, role, allowedLibraries)
                }
            }
        }
    }

    fun logout(token: String) {
        if (!OpaqueToken.isValid(token)) return
        dataSource.connection.use { connection ->
            connection.prepareStatement("DELETE FROM user_session WHERE token_hash = ?").use { statement ->
                statement.setString(1, OpaqueToken.hash(token))
                statement.executeUpdate()
            }
        }
    }

    private data class StoredUser(
        val id: Long,
        val username: String,
        val passwordHash: String,
        val role: String,
        val enabled: Boolean,
    )
}
