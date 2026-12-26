package su.nnedition.kord.security

import java.time.Instant

data class LocalSessionToken(val token: String, val expiresAt: Instant)
