package su.nnedition.kord.repository.auth

import java.time.Instant
import su.nnedition.kord.domain.user.ClientPlayer
import su.nnedition.kord.domain.user.PlayerInfo

interface ClientPlayerRepository {
    fun register(id: String, create: Boolean, user: Long, binding: String, info: PlayerInfo, now: Instant): Boolean
    fun accepts(id: String, user: Long, binding: String, now: Instant): Boolean
    fun list(user: Long?, now: Instant): List<ClientPlayer>
    fun remove(id: String, user: Long): Boolean
    fun enable(id: String, enabled: Boolean): Boolean
}
