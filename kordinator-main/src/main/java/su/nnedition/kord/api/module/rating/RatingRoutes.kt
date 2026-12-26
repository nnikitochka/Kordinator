package su.nnedition.kord.api.module.rating

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.MediaCatalogService
import su.nnedition.kord.service.UserRatingService
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.support.decodeKordinatorCatalogId
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.api.support.respondJson

fun Route.ratingRoutes(
    service: UserRatingService?,
    mediaCatalog: MediaCatalogService?,
    databaseDispatcher: CoroutineDispatcher,
    accountDispatcher: CoroutineDispatcher,
) {
    get("/tracks/{id}/rating") {
        val ratingService = service
        val catalog = mediaCatalog
        if (ratingService == null || catalog == null) {
            return@get call.respondUnavailable("Rating storage is not configured")
        }
        val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val trackId = call.parameters["id"]?.toLongOrNull()
        if (trackId == null || trackId < 0) {
            return@get call.respondInvalidRequest("Track ID must be a non-negative number")
        }
        if (withContext(databaseDispatcher) { catalog.track(trackId, user.catalogLibraryScope()) } == null) {
            return@get call.respond(HttpStatusCode.NotFound)
        }
        val rating = withContext(accountDispatcher) { ratingService.get(user.id, trackId) }
        call.respondJson(TrackRatingResponse(rating))
    }

    put("/tracks/{id}/rating") {
        val ratingService = service ?: return@put call.respondUnavailable("Rating storage is not configured")
        val user = call.principal<LocalUserPrincipal>() ?: return@put call.respond(HttpStatusCode.Unauthorized)
        val trackId = call.parameters["id"]?.toLongOrNull()
        if (trackId == null || trackId < 0) {
            return@put call.respondInvalidRequest("Track ID must be a non-negative number")
        }
        val request = call.receiveJsonRequest<SetTrackRatingRequest>("Expected rating from 0 to 5") ?: return@put
        val saved = try {
            withContext(databaseDispatcher) {
                ratingService.set(user.id, trackId, request.rating, user.catalogLibraryScope())
            }
        } catch (failure: IllegalArgumentException) {
            return@put call.respondInvalidRequest(failure.message ?: "Rating is invalid")
        }
        if (saved) call.respond(HttpStatusCode.NoContent) else call.respond(HttpStatusCode.NotFound)
    }

    get("/albums/{id}/rating") {
        val ratingService = service
            ?: return@get call.respondUnavailable("Rating storage is not configured")
        val catalog = mediaCatalog
            ?: return@get call.respondUnavailable("Track catalog is not configured")
        val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val selector = call.parameters["id"]?.decodeKordinatorCatalogId()
            ?: return@get call.respondInvalidRequest("Album ID is invalid")
        val scope = user.catalogLibraryScope()
        if (withContext(databaseDispatcher) { catalog.album(selector.first, selector.second, scope) } == null) {
            return@get call.respond(HttpStatusCode.NotFound)
        }
        val rating = withContext(accountDispatcher) { ratingService.getAlbum(user.id, selector.first, selector.second) }
        call.respondJson(AlbumRatingResponse(rating))
    }

    put("/albums/{id}/rating") {
        val ratingService = service
            ?: return@put call.respondUnavailable("Rating storage is not configured")
        val user = call.principal<LocalUserPrincipal>() ?: return@put call.respond(HttpStatusCode.Unauthorized)
        val selector = call.parameters["id"]?.decodeKordinatorCatalogId()
            ?: return@put call.respondInvalidRequest("Album ID is invalid")
        val request = call.receiveJsonRequest<SetTrackRatingRequest>("Expected rating from 0 to 5") ?: return@put
        val saved = try {
            withContext(databaseDispatcher) {
                ratingService.setAlbum(user.id, selector.first, selector.second, request.rating, user.catalogLibraryScope())
            }
        } catch (failure: IllegalArgumentException) {
            return@put call.respondInvalidRequest(failure.message ?: "Rating is invalid")
        }
        if (saved) call.respond(HttpStatusCode.NoContent) else call.respond(HttpStatusCode.NotFound)
    }
}
