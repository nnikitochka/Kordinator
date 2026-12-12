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
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.KtorCoreMediaCatalogService
import su.nnedition.kord.service.ScrobbleService
import su.nnedition.kord.service.ScrobblingSettingsInput
import su.nnedition.kord.api.error.ApiError
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson

fun Route.scrobbleRoutes(
    service: ScrobbleService?,
    mediaCatalog: KtorCoreMediaCatalogService?,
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
            require(request.lastFmUsername == null || request.lastFmUsername.length <= 255) { "Last.fm username is too long" }
            require(listOf(request.lastFmPassword, request.listenBrainzToken)
                .all { it == null || it.toByteArray(Charsets.UTF_8).size <= 1000 }) { "Secret is too long" }
            require(request.listenBrainzUrl == null || request.listenBrainzUrl.length <= 2048) { "URL is too long" }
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
            call.respondJson(ApiError("invalid_request", "Invalid scrobbling settings"), HttpStatusCode.BadRequest)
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
            return@post call.respondJson(
                ApiError("unavailable", "Scrobble processing is not configured"), HttpStatusCode.ServiceUnavailable,
            )
        }
        val user = call.principal<LocalUserPrincipal>() ?: return@post call.respond(HttpStatusCode.Unauthorized)
        val trackId = call.parameters["id"]?.toLongOrNull()
        if (trackId == null || trackId < 0) {
            return@post call.respondJson(
                ApiError("invalid_request", "Track ID must be a non-negative number"), HttpStatusCode.BadRequest,
            )
        }
        val request = call.receiveJsonRequest<ScrobbleTrackRequest>("Expected optional ISO-8601 time and submission flag") ?: return@post
        val time = try {
            request.time?.let(Instant::parse)
        } catch (_: Exception) {
            return@post call.respondJson(ApiError("invalid_request", "Time must be ISO-8601"), HttpStatusCode.BadRequest)
        }
        if (withContext(dispatcher) { catalog.track(trackId, user.libraryScope()) } == null) {
            return@post call.respond(HttpStatusCode.NotFound)
        }
        val recorded = withContext(dispatcher) {
            scrobbleService.scrobble(user.id, user.username, trackId, time, request.submission)
        }
        if (recorded) call.respond(HttpStatusCode.NoContent) else call.respond(HttpStatusCode.NotFound)
    }
}

private fun LocalUserPrincipal.libraryScope() = if (role == "ADMIN") null else allowedLibraryIds
