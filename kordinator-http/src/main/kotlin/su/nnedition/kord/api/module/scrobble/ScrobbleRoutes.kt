package su.nnedition.kord.api.module.scrobble

import io.ktor.http.HttpStatusCode
import io.ktor.http.HttpHeaders
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.server.routing.delete
import java.net.URI
import java.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.MediaCatalogService
import su.nnedition.kord.service.ScrobbleService
import su.nnedition.kord.api.module.player.requirePlayer
import su.nnedition.kord.service.playback.PlayerRegistry
import su.nnedition.kord.service.ScrobblingSettingsInput
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson

fun Route.scrobbleRoutes(
    players: PlayerRegistry?,
    service: ScrobbleService?,
    mediaCatalog: MediaCatalogService?,
    dispatcher: CoroutineDispatcher,
) {
    get("/me/scrobbling") {
        val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val settings = service?.settings ?: return@get call.respond(HttpStatusCode.ServiceUnavailable)
        val config = withContext(dispatcher) { settings.get(user.id) }
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        call.respondJson(ScrobblingSettingsResponse(
            config?.lastFmEnabled ?: false, config?.lastFmUsername, config?.hasLastFmPassword ?: false,
            config?.listenBrainzEnabled ?: false, config?.hasListenBrainzToken ?: false, config?.listenBrainzUrl,
        ))
    }
    put("/me/scrobbling") {
        val user = call.principal<LocalUserPrincipal>() ?: return@put call.respond(HttpStatusCode.Unauthorized)
        val settings = service?.settings ?: return@put call.respond(HttpStatusCode.ServiceUnavailable)
        val request = call.receiveJsonRequest<ScrobblingSettingsRequest>("Expected scrobbling settings") ?: return@put
        try {
            require((request.lastFmUsername?.length ?: 0) <= 255) { "Last.fm username is too long" }
            require(listOf(request.lastFmPassword, request.listenBrainzToken)
                .all { it == null || it.toByteArray(Charsets.UTF_8).size <= 1000 }) { "Secret is too long" }
            require((request.listenBrainzUrl?.length ?: 0) <= 2048) { "URL is too long" }
            require(!request.lastFmEnabled || !request.lastFmUsername.isNullOrBlank() && !request.lastFmPassword.isNullOrBlank()) {
                "Last.fm username and password are required"
            }
            require(!request.listenBrainzEnabled || !request.listenBrainzToken.isNullOrBlank()) { "ListenBrainz token is required" }
            request.listenBrainzUrl?.let {
                val uri = URI.create(it)
                require(uri.scheme.equals("https", true) && uri.host != null && uri.userInfo == null && uri.fragment == null) {
                    "ListenBrainz URL must be an HTTPS URL"
                }
            }
            withContext(dispatcher) {
                settings.save(user.id, ScrobblingSettingsInput(
                    request.lastFmUsername, request.lastFmPassword, request.lastFmEnabled,
                    request.listenBrainzToken, request.listenBrainzUrl, request.listenBrainzEnabled,
                ))
            }
            call.response.headers.append(HttpHeaders.CacheControl, "no-store")
            call.respond(HttpStatusCode.NoContent)
        } catch (_: IllegalArgumentException) {
            call.respondInvalidRequest("Invalid scrobbling settings")
        }
    }
    delete("/me/scrobbling") {
        val user = call.principal<LocalUserPrincipal>() ?: return@delete call.respond(HttpStatusCode.Unauthorized)
        val settings = service?.settings ?: return@delete call.respond(HttpStatusCode.ServiceUnavailable)
        withContext(dispatcher) { settings.disable(user.id) }
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        call.respond(HttpStatusCode.NoContent)
    }
    post("/tracks/{id}/scrobble") {
        val scrobbleService = service
        val catalog = mediaCatalog
        if (scrobbleService == null || catalog == null) {
            return@post call.respondUnavailable("Scrobble processing is not configured")
        }
        val user = call.principal<LocalUserPrincipal>() ?: return@post call.respond(HttpStatusCode.Unauthorized)
        val trackId = call.parameters["id"]?.toLongOrNull()
        if (trackId == null || trackId < 0) {
            return@post call.respondInvalidRequest("Track ID must be a non-negative number")
        }
        val request = call.receiveJsonRequest<ScrobbleTrackRequest>("Expected optional ISO-8601 time and submission flag") ?: return@post
        val playerId = call.requirePlayer(players) ?: return@post
        val time = try {
            request.time?.let(Instant::parse)
        } catch (_: Exception) {
            return@post call.respondInvalidRequest("Time must be ISO-8601")
        }
        if (withContext(dispatcher) { catalog.track(trackId, user.catalogLibraryScope()) } == null) {
            return@post call.respond(HttpStatusCode.NotFound)
        }
        val recorded = withContext(dispatcher) {
            scrobbleService.scrobble(user.id, trackId, time, request.submission)
        }
        if (!recorded) return@post call.respond(HttpStatusCode.NotFound)
        players?.scrobbled(user, playerId, trackId, time)
        call.respond(HttpStatusCode.NoContent)
    }
}
