package su.nnedition.kord.repository.auth

import java.time.Instant
import su.nnedition.kord.domain.user.LoginAccount
import su.nnedition.kord.domain.user.SessionAccount

interface SessionRepository {
    fun loginAccount(username: String): LoginAccount?
    fun insert(userId: Long, tokenHash: String, createdAt: Instant, expiresAt: Instant)
    fun findActive(tokenHash: String, now: Instant): SessionAccount?
    fun delete(tokenHash: String)
}
