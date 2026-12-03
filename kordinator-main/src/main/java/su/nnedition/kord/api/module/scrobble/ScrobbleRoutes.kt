package su.nnedition.kord.api.module.scrobble

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import java.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.KtorCoreMediaCatalogService
import su.nnedition.kord.service.StandaloneScrobbleService
import su.nnedition.kord.api.error.ApiError
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson

fun Route.scrobbleRoutes(
    service: StandaloneScrobbleService?,
    mediaCatalog: KtorCoreMediaCatalogService?,
    dispatcher: CoroutineDispatcher,
) {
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
            scrobbleService.scrobble(user.username, trackId, time, request.submission)
        }
        if (recorded) call.respond(HttpStatusCode.NoContent) else call.respond(HttpStatusCode.NotFound)
    }
}

private fun LocalUserPrincipal.libraryScope() = if (role == "ADMIN") null else allowedLibraryIds
