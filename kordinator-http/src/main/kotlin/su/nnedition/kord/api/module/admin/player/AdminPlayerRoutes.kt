package su.nnedition.kord.api.module.admin.player

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import su.nnedition.kord.domain.PlayerTechnology
import su.nnedition.kord.domain.TranscodeScheme
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.error.respondError
import su.nnedition.kord.api.error.respondForbidden
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.module.admin.settings.AdminPlayersResponse
import su.nnedition.kord.api.module.admin.settings.AdminTranscodingOption
import su.nnedition.kord.api.module.admin.settings.UpdatePlayerSettingsRequest
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.toAdminPlayerResponse

fun Route.adminPlayerRoutes(
    context: ApiContext,
) {
    get("/admin/players") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondForbidden("Administrator role required")
            return@get
        }
        val players = context.playback.players
            ?: return@get call.respondUnavailable("Player settings are not configured")
        val transcoding = context.playback.transcoding
            ?: return@get call.respondUnavailable("Transcoding settings are not configured")
        call.respondJson(AdminPlayersResponse(
                items = players.getAllPlayers().map { it.toAdminPlayerResponse(transcoding) },
                transcoding = transcoding.allTranscodings.map {
                    AdminTranscodingOption(requireNotNull(it.id), requireNotNull(it.name))
                },
                schemes = TranscodeScheme.entries.map { it.name },
                technologies = PlayerTechnology.entries.map { it.name },
        ))
    }
    put("/admin/players/{id}") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondForbidden("Administrator role required")
            return@put
        }
        val players = context.playback.players
            ?: return@put call.respondUnavailable("Player settings are not configured")
        val transcoding = context.playback.transcoding
            ?: return@put call.respondUnavailable("Transcoding settings are not configured")
        val id = call.parameters["id"]?.toIntOrNull()?.takeIf { it > 0 }
            ?: return@put call.respondInvalidRequest("Player ID must be a positive number")
        val player = players.getPlayerById(id)
            ?: return@put call.respondError("player_not_found", "Player does not exist", HttpStatusCode.NotFound)
        val request = call.receiveJsonRequest<UpdatePlayerSettingsRequest>("Expected a complete player settings object") ?: return@put
        val technology = try { PlayerTechnology.valueOf(request.technology) } catch (_: IllegalArgumentException) {
            call.respondError("invalid_player", "Unknown player technology", HttpStatusCode.BadRequest)
            return@put
        }
        val scheme = try { TranscodeScheme.valueOf(request.transcodeScheme) } catch (_: IllegalArgumentException) {
            call.respondError("invalid_player", "Unknown transcoding scheme", HttpStatusCode.BadRequest)
            return@put
        }
        val availableIds = transcoding.allTranscodings.map { it.id }.toSet()
        if (request.transcodingIds.distinct().size != request.transcodingIds.size || !availableIds.containsAll(request.transcodingIds)) {
            call.respondError("invalid_player", "Transcoding profile IDs must be unique and exist", HttpStatusCode.BadRequest)
            return@put
        }
        val normalizedName = request.name.trim().ifEmpty { null }
        player.name = normalizedName
        player.dynamicIp = request.dynamicIp
        player.autoControlEnabled = request.autoControlEnabled
        player.m3uBomEnabled = request.m3uBomEnabled
        player.technology = technology
        player.transcodeScheme = scheme
        players.updatePlayer(player)
        transcoding.setTranscodingsForPlayer(player, request.transcodingIds.toIntArray())
        call.respondJson(player.toAdminPlayerResponse(transcoding))
    }
    post("/admin/players/{id}/clone") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@post call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondForbidden("Administrator role required")
            return@post
        }
        val players = context.playback.players
            ?: return@post call.respondUnavailable("Player settings are not configured")
        val transcoding = context.playback.transcoding
            ?: return@post call.respondUnavailable("Transcoding settings are not configured")
        val id = call.parameters["id"]?.toIntOrNull()?.takeIf { it > 0 }
            ?: return@post call.respondInvalidRequest("Player ID must be a positive number")
        if (players.getPlayerById(id) == null) {
            call.respondError("player_not_found", "Player does not exist", HttpStatusCode.NotFound)
            return@post
        }
        call.respondJson(players.clonePlayer(id).toAdminPlayerResponse(transcoding), HttpStatusCode.Created)
    }
    delete("/admin/players/{id}") {
        val actor = call.principal<LocalUserPrincipal>() ?: return@delete call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondForbidden("Administrator role required")
            return@delete
        }
        val players = context.playback.players
            ?: return@delete call.respondUnavailable("Player settings are not configured")
        val id = call.parameters["id"]?.toIntOrNull()?.takeIf { it > 0 }
            ?: return@delete call.respondInvalidRequest("Player ID must be a positive number")
        if (players.getPlayerById(id) == null) {
            call.respondError("player_not_found", "Player does not exist", HttpStatusCode.NotFound)
            return@delete
        }
        players.removePlayerById(id)
        call.respond(HttpStatusCode.NoContent)
    }
}
