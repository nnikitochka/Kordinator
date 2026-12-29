package su.nnedition.kord.api.module.user.playback

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.authDispatcher
import su.nnedition.kord.api.error.respondError
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.module.bookmark.bookmarkRoutes
import su.nnedition.kord.api.module.listening.listeningRoutes
import su.nnedition.kord.api.module.rating.ratingRoutes
import su.nnedition.kord.api.module.scrobble.scrobbleRoutes
import su.nnedition.kord.api.scanDispatcher
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.toNowPlayingResponse
import su.nnedition.kord.api.support.toResponse
import su.nnedition.kord.security.LocalUserPrincipal

fun Route.userPlaybackRoutes(
    context: ApiContext,
) {
    get("/now-playing") {
        call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val status = context.monitoring.status
            ?: return@get call.respondUnavailable("Playback status service is not configured")
        val playing = withContext(Dispatchers.IO) {
            (status.getActivePlays() + status.getInactivePlays()).mapNotNull { it.toNowPlayingResponse() }
        }
        call.respondJson(playing)
    }
    get("/me/play-queue") {
        val service = context.playback.queue
        val catalog = context.catalog.media
        if (service == null || catalog == null) {
            call.respondUnavailable("Playback queue storage is not configured")
            return@get
        }
        val user = call.principal<LocalUserPrincipal>()
            ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val queue = withContext(authDispatcher) { service.get(user.id) }
        call.respondJson(queue.toResponse(catalog, user.catalogLibraryScope()))
    }
    put("/me/play-queue") {
        val service = context.playback.queue
        val catalog = context.catalog.media
        if (service == null || catalog == null) {
            call.respondUnavailable("Playback queue storage is not configured")
            return@put
        }
        val user = call.principal<LocalUserPrincipal>()
            ?: return@put call.respond(HttpStatusCode.Unauthorized)
        val request = call.receiveJsonRequest<SavePlayQueueRequest>("Expected trackIds and optional currentTrackId and positionMillis") ?: return@put
        val queue = try {
            withContext(scanDispatcher) {
                service.save(
                    user.id,
                    request.trackIds,
                    request.currentTrackId,
                    request.positionMillis,
                    user.catalogLibraryScope(),
                )
            }
        } catch (failure: IllegalArgumentException) {
            call.respondError("invalid_queue", failure.message ?: "Queue is invalid", HttpStatusCode.BadRequest)
            return@put
        }
        call.respondJson(queue.toResponse(catalog, user.catalogLibraryScope()))
    }
    delete("/me/play-queue") {
        val service = context.playback.queue
        if (service == null) {
            call.respondUnavailable("Playback queue storage is not configured")
            return@delete
        }
        val user = call.principal<LocalUserPrincipal>()
            ?: return@delete call.respond(HttpStatusCode.Unauthorized)
        withContext(authDispatcher) { service.clear(user.id) }
        call.respond(HttpStatusCode.NoContent)
    }

    bookmarkRoutes(context.playback.bookmarks, scanDispatcher, authDispatcher)

    get("/tracks/{id}/note") {
        val service = context.collection.notes
        val catalog = context.catalog.media
        if (service == null || catalog == null) {
            call.respondUnavailable("Track note storage is not configured")
            return@get
        }
        val user = call.principal<LocalUserPrincipal>()
            ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val trackId = call.parameters["id"]?.toLongOrNull()
        if (trackId == null || trackId < 0) {
            call.respondInvalidRequest("Track ID must be a non-negative number")
            return@get
        }
        if (catalog.track(trackId, user.catalogLibraryScope()) == null) {
            call.respond(HttpStatusCode.NotFound)
            return@get
        }
        val note = withContext(authDispatcher) { service.get(user.id, trackId) }
        call.respondJson(TrackNoteResponse(trackId, note?.note, note?.createdAt?.toString(), note?.updatedAt?.toString()))
    }
    put("/tracks/{id}/note") {
        val service = context.collection.notes
        if (service == null) {
            call.respondUnavailable("Track note storage is not configured")
            return@put
        }
        val user = call.principal<LocalUserPrincipal>()
            ?: return@put call.respond(HttpStatusCode.Unauthorized)
        val trackId = call.parameters["id"]?.toLongOrNull()
        if (trackId == null || trackId < 0) {
            call.respondInvalidRequest("Track ID must be a non-negative number")
            return@put
        }
        val request = call.receiveJsonRequest<SetTrackNoteRequest>("Expected a non-empty note") ?: return@put
        val saved = try {
            withContext(scanDispatcher) {
                service.set(user.id, trackId, request.note, user.catalogLibraryScope())
            }
        } catch (failure: IllegalArgumentException) {
            call.respondInvalidRequest(failure.message ?: "Note is invalid")
            return@put
        }
        if (saved) call.respond(HttpStatusCode.NoContent) else call.respond(HttpStatusCode.NotFound)
    }
    delete("/tracks/{id}/note") {
        val service = context.collection.notes
        if (service == null) {
            call.respondUnavailable("Track note storage is not configured")
            return@delete
        }
        val user = call.principal<LocalUserPrincipal>()
            ?: return@delete call.respond(HttpStatusCode.Unauthorized)
        val trackId = call.parameters["id"]?.toLongOrNull()
        if (trackId == null || trackId < 0) {
            call.respondInvalidRequest("Track ID must be a non-negative number")
            return@delete
        }
        val deleted = withContext(scanDispatcher) {
            service.delete(user.id, trackId, user.catalogLibraryScope())
        }
        if (deleted) call.respond(HttpStatusCode.NoContent) else call.respond(HttpStatusCode.NotFound)
    }
    ratingRoutes(context.collection.ratings, context.catalog.media, scanDispatcher, authDispatcher)
    listeningRoutes(context.accounts.auth?.players, context.playback.listening, scanDispatcher)
    scrobbleRoutes(context.accounts.auth?.players, context.playback.scrobbling, context.catalog.media, scanDispatcher)
}
