package su.nnedition.kord.api.module.player

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import java.util.UUID
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.authDispatcher
import su.nnedition.kord.api.error.respondError
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.module.admin.AdminRoutes
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.domain.user.PlayerInfo
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.playback.PlaybackSnapshot
import su.nnedition.kord.service.playback.PlaybackState
import su.nnedition.kord.service.playback.PlayerRegistry

private fun String.uuid() = runCatching { UUID.fromString(this).toString() }.getOrNull()?.takeIf { it == this }

internal suspend fun ApplicationCall.requirePlayer(players: PlayerRegistry?, shareToken: String? = null): String? {
    val id = (request.headers["X-Player-Id"] ?: request.queryParameters["playerId"])?.uuid()
    if (id == null) {
        respondError("player_required", "A registered X-Player-Id is required", HttpStatusCode.BadRequest)
        return null
    }
    val user = principal<LocalUserPrincipal>()
    val valid = when {
        players == null -> false
        shareToken != null -> players.acceptsGuest(shareToken, id)
        user != null -> withContext(authDispatcher) { players.accepts(user, id) }
        else -> false
    }
    if (!valid) {
        respondError("invalid_player", "Player is not registered for this session", HttpStatusCode.Forbidden)
        return null
    }
    return id
}

private suspend fun ApplicationCall.register(players: PlayerRegistry, token: String? = null) {
    val request = receiveJsonRequest<RegisterPlayerRequest>("Expected client, version and platform") ?: return
    fun String.valid(limit: Int) = isNotBlank() && length <= limit && none(Char::isISOControl)
    if (!request.client.valid(100) || !request.version.valid(100) || !request.platform.valid(128) ||
        request.device?.valid(255) == false || request.id?.let { it.uuid() == null } == true
    ) return respondInvalidRequest("Invalid player metadata")
    val info = PlayerInfo(request.client.trim(), request.version.trim(), request.platform.trim(), request.device?.trim())
    val user = principal<LocalUserPrincipal>()
    val id = if (token != null) players.guest(token, request.id, info) else {
        checkNotNull(user)
        withContext(authDispatcher) { players.register(user, request.id, info) }
    }
    if (id == null) {
        if (user != null && withContext(authDispatcher) { players.list(user.id).any { it.player.id == request.id } }) {
            return respond(HttpStatusCode.Forbidden)
        }
        return respond(if (request.id == null) HttpStatusCode.TooManyRequests else HttpStatusCode.NotFound)
    }
    respondJson(RegisteredPlayer(id))
}

internal fun Route.guestPlayerRoutes(api: ApiContext) {
    post("/api/v1/public/shares/{token}/players") {
        val token = call.parameters["token"] ?: return@post call.respond(HttpStatusCode.NotFound)
        val players = api.accounts.auth?.players ?: return@post call.respond(HttpStatusCode.ServiceUnavailable)
        if (!withContext(authDispatcher) { api.collection.shares?.active(token) == true }) {
            return@post call.respond(HttpStatusCode.NotFound)
        }
        call.register(players, token)
    }
    put("/api/v1/public/shares/{token}/player/playback") {
        val token = call.parameters["token"] ?: return@put call.respond(HttpStatusCode.NotFound)
        val players = api.accounts.auth?.players ?: return@put call.respond(HttpStatusCode.ServiceUnavailable)
        call.updatePlayback(api, players, token)
    }
}

internal fun Route.playerRoutes(api: ApiContext) {
    val players = requireNotNull(api.accounts.auth).players
    post("/players") { call.register(players) }
    get("/me/players") {
        val user = requireNotNull(call.principal<LocalUserPrincipal>())
        call.respondJson(api.devices(players, user, false))
    }
    delete("/me/players/{id}") {
        val user = requireNotNull(call.principal<LocalUserPrincipal>())
        val id = call.parameters["id"]?.uuid() ?: return@delete call.respondInvalidRequest("Invalid player ID")
        val removed = withContext(authDispatcher) { players.remove(user.id, id) }
        call.respond(if (removed) HttpStatusCode.NoContent else HttpStatusCode.NotFound)
    }
    put("/me/player/playback") { call.updatePlayback(api, players) }
}

private suspend fun ApplicationCall.updatePlayback(api: ApiContext, players: PlayerRegistry, token: String? = null) {
    val body = receiveJsonRequest<PlaybackUpdate>("Expected playback state") ?: return
    if (token != null && !withContext(authDispatcher) { api.collection.shares?.active(token, body.trackId) == true }) {
        return respond(HttpStatusCode.NotFound)
    }
    val id = requirePlayer(players, token) ?: return
    if (body.state == "HEARTBEAT") return respond(HttpStatusCode.NoContent)
    val state = PlaybackState.entries.find { it.name == body.state }
        ?: return respondInvalidRequest("Unknown playback state")
    val user = principal<LocalUserPrincipal>()
    val snapshot = if (state == PlaybackState.IDLE || state == PlaybackState.OFFLINE) PlaybackSnapshot(state) else {
        val track = body.trackId ?: return respondInvalidRequest("Expected trackId")
        if (body.sessionId?.let { it.uuid() == null } == true || (body.positionMs ?: 0) < 0) {
            return respondInvalidRequest("Invalid session or position")
        }
        if (token == null) {
            withContext(authDispatcher) { api.catalog.media?.track(track, requireNotNull(user).catalogLibraryScope()) }
                ?: return respond(HttpStatusCode.NotFound)
        }
        PlaybackSnapshot(state, body.sessionId, track, body.positionMs)
    }
    if (token == null) players.report(requireNotNull(user), id, snapshot)
    else players.reportGuest(token, id, snapshot)
    respond(HttpStatusCode.NoContent)
}

internal fun AdminRoutes.adminDeviceRoutes(api: ApiContext) {
    val players = requireNotNull(api.accounts.auth).players
    get("/players", noStore = true) { call.respondJson(api.devices(players, it, true)) }
    get("/now-playing", noStore = true) {
        call.respondJson(api.devices(players, it, true, playingOnly = true))
    }
    put("/players/{id}") {
        val id = call.parameters["id"]?.uuid() ?: return@put call.respondInvalidRequest("Invalid player ID")
        val access = call.receiveJsonRequest<PlayerAccess>("Expected enabled") ?: return@put
        val updated = withContext(authDispatcher) { players.enable(id, access.enabled) }
        call.respond(if (updated) HttpStatusCode.NoContent else HttpStatusCode.NotFound)
    }
}

internal suspend fun ApiContext.devices(players: PlayerRegistry, user: LocalUserPrincipal, admin: Boolean, playingOnly: Boolean = false) =
    withContext(authDispatcher) {
        val entries = if (playingOnly) players.nowPlaying() else players.list(if (admin) null else user.id)
        val ids = entries.mapNotNull { it.playback.trackId }.distinct()
        val tracks = if (ids.isEmpty()) emptyMap() else catalog.media?.tracksByCoreIds(ids, user.catalogLibraryScope())
            .orEmpty().associateBy { it.id }
        entries.map { (player, playback) ->
            val info = player.info
            val track = tracks[playback.trackId]
            PlayerResponse(
                player.id, player.userId, player.username, info.client, info.version, info.platform, info.device,
                player.createdAt.toString(), player.lastSeenAt.toString(), player.enabled, playback.state.name,
                track?.id, playback.positionMs, track?.title, track?.artist,
            )
        }
    }
