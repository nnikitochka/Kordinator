package su.nnedition.kord.security

import java.time.Instant

data class LocalUserPrincipal(
    val id: Long,
    val username: String,
    val role: String,
    val allowedLibraryIds: Set<Long> = emptySet(),
)

data class LocalUserAccount(val id: Long, val username: String, val role: String, val enabled: Boolean, val email: String? = null)

data class LocalSessionToken(val token: String, val expiresAt: Instant)

data class PasswordRecoveryDelivery(val username: String, val email: String, val token: String)

class LastEnabledAdministratorException : IllegalStateException("At least one enabled administrator must remain")
