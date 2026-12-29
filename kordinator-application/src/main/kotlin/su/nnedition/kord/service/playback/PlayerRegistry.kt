package su.nnedition.kord.service.playback

import java.time.Clock
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import su.nnedition.kord.domain.user.ClientPlayer
import su.nnedition.kord.domain.user.PlayerInfo
import su.nnedition.kord.repository.auth.ClientPlayerRepository
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.security.local.OpaqueToken

class PlayerRegistry(private val storage: ClientPlayerRepository, private val clock: Clock) {
    private data class Live(val binding: String, val seen: Instant, val playback: PlaybackSnapshot)
    private data class Guest(val binding: String, val player: ClientPlayer)
    private val live = ConcurrentHashMap<String, Live>()
    private val guests = LinkedHashMap<String, Guest>()
    private val offline = PlaybackSnapshot(PlaybackState.OFFLINE)
    private val idle = PlaybackSnapshot(PlaybackState.IDLE)

    fun register(user: LocalUserPrincipal, previous: String?, info: PlayerInfo): String? {
        val id = previous ?: UUID.randomUUID().toString()
        val now = clock.instant()
        if (!storage.register(id, previous == null, user.id, user.sessionHash, info, now)) return null
        live[id] = Live(user.sessionHash, now, idle)
        return id
    }

    fun accepts(user: LocalUserPrincipal, id: String): Boolean {
        val now = clock.instant()
        if (!storage.accepts(id, user.id, user.sessionHash, now)) return false
        touch(id, user.sessionHash, now)
        return true
    }

    private fun touch(id: String, binding: String, now: Instant) {
        live.compute(id) { _, old ->
            if (old == null || old.binding != binding || old.seen.plusSeconds(45) <= now) Live(binding, now, idle)
            else old.copy(seen = now)
        }
    }

    fun report(user: LocalUserPrincipal, id: String, playback: PlaybackSnapshot) =
        update(user.sessionHash, id, playback)

    fun reportGuest(token: String, id: String, playback: PlaybackSnapshot) =
        update(OpaqueToken.hash(token), id, playback)

    private fun update(binding: String, id: String, playback: PlaybackSnapshot) {
        live.computeIfPresent(id) { _, old ->
            if (old.binding != binding) old else old.copy(playback = playback, seen = clock.instant())
        }
    }

    // Повторная отправка журнала никогда не начинает воспроизведение и не меняет трек.
    fun progress(user: LocalUserPrincipal, id: String, session: UUID, track: Long, position: Long) {
        live.computeIfPresent(id) { _, old ->
            val current = old.playback
            if (old.binding != user.sessionHash || current.state != PlaybackState.PLAYING ||
                current.sessionId != session.toString() || current.trackId != track ||
                position <= (current.positionMs ?: 0L)
            ) old else old.copy(playback = current.copy(positionMs = position))
        }
    }

    @Synchronized
    fun guest(token: String, previous: String?, info: PlayerInfo): String? {
        val now = clock.instant()
        expireGuests(now)
        val binding = OpaqueToken.hash(token)
        val old = previous?.let { guests[it] }
        if (previous != null && old?.binding != binding) return null
        if (old == null && guests.size >= 1024) return null
        val id = previous ?: UUID.randomUUID().toString()
        guests[id] = Guest(binding, ClientPlayer(id, null, null, info, old?.player?.createdAt ?: now, now, true, true))
        touch(id, binding, now)
        return id
    }

    @Synchronized
    fun acceptsGuest(token: String, id: String): Boolean {
        val guest = guests[id] ?: return false
        val now = clock.instant()
        if (guest.binding != OpaqueToken.hash(token) || guest.player.lastSeenAt.plusSeconds(3600) <= now) return false
        guests[id] = guest.copy(player = guest.player.copy(lastSeenAt = now))
        touch(id, guest.binding, now)
        return true
    }

    @Synchronized
    private fun expireGuests(now: Instant) {
        guests.entries.removeIf {
            val expired = it.value.player.lastSeenAt.plusSeconds(3600) <= now
            if (expired) live.remove(it.key)
            expired
        }
    }

    fun list(userId: Long?): List<PlayerStatus> {
        val now = clock.instant()
        val accounts = storage.list(userId, now)
        val players = if (userId != null) accounts else accounts + synchronized(this) {
            expireGuests(now)
            guests.values.map { it.player }
        }
        live.entries.removeIf { it.value.seen.plusSeconds(45) <= now }
        return players.map { player ->
            val active = live[player.id]?.takeIf { player.enabled && player.sessionActive }
            PlayerStatus(player.copy(lastSeenAt = active?.seen ?: player.lastSeenAt), active?.playback ?: offline)
        }
    }

    fun remove(userId: Long, id: String) = storage.remove(id, userId).also { if (it) live.remove(id) }
    fun enable(id: String, enabled: Boolean) = storage.enable(id, enabled).also { if (it) live.remove(id) }
}
