package su.nnedition.kord.security.local

import java.time.Clock
import su.nnedition.kord.repository.auth.LocalAuthRepository

internal class AccountRegistration(
    private val accounts: LocalAuthRepository,
    private val clock: Clock,
) {
    fun createUser(username: String, password: String, role: String, email: String?): Long {
        validateUsername(username)
        validatePassword(password)
        require(role in ALLOWED_ROLES) { "Unsupported account role" }
        val normalizedEmail = normalizeEmail(email)
        val passwordHash = PasswordHash.hash(password)
        return accounts.updateIdentity {
            insertUser(username, passwordHash, role, normalizedEmail, clock.instant())
        }
    }

    fun requiresInitialAdmin(): Boolean = accounts.requiresInitialAdmin()

    fun createInitialAdmin(username: String, password: String): Long {
        validateUsername(username)
        validatePassword(password)
        return accounts.createInitialAdmin(username, PasswordHash.hash(password), clock.instant())
    }
}
