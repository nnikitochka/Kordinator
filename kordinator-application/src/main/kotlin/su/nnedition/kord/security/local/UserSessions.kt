package su.nnedition.kord.security.local

import java.time.Clock
import java.time.Duration
import su.nnedition.kord.repository.auth.SessionRepository
import su.nnedition.kord.security.LocalSessionToken
import su.nnedition.kord.security.LocalUserPrincipal

internal class UserSessions(
    private val sessions: SessionRepository,
    private val clock: Clock,
    private val sessionDuration: Duration,
) {
    private val dummyPasswordHash: String by lazy { PasswordHash.hash("constant-time-login-dummy-password") }

    fun login(username: String, password: String): LocalSessionToken? {
        val user = sessions.loginAccount(username)
        val passwordMatches = PasswordHash.verify(password, user?.passwordHash ?: dummyPasswordHash)
        if (user == null || !user.enabled || !passwordMatches) return null

        val token = OpaqueToken.issue()
        val now = clock.instant()
        val expiresAt = now.plus(sessionDuration)
        sessions.insert(user.id, OpaqueToken.hash(token), now, expiresAt)
        return LocalSessionToken(token, expiresAt)
    }

    fun authenticate(token: String): LocalUserPrincipal? {
        if (!OpaqueToken.isValid(token)) return null
        val hash = OpaqueToken.hash(token)
        val user = sessions.findActive(hash, clock.instant()) ?: return null
        return LocalUserPrincipal(user.id, user.username, user.role, user.libraryIds).also { it.sessionHash = hash }
    }

    fun logout(token: String) {
        if (OpaqueToken.isValid(token)) sessions.delete(OpaqueToken.hash(token))
    }
}
