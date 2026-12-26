package su.nnedition.kord.api.module.favorite.track

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.FavoriteService
import su.nnedition.kord.domain.catalog.CatalogTrack
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.module.favorite.parsePage
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.toResponse

fun Route.favoriteTrackRoutes(
    favoriteService: FavoriteService?,
    dispatcher: CoroutineDispatcher,
) {
    get("/favorites/tracks") {
        val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        favoriteService ?: return@get call.respondUnavailable("Favorite storage is not configured")
        val page = parsePage(
            call.request.queryParameters["limit"],
            call.request.queryParameters["offset"]
        ) ?: return@get call.respondInvalidRequest("Limit must be between 1 and 100 and offset non-negative")

        val scope = user.catalogLibraryScope()
        val tracks = withContext(dispatcher) { favoriteService.list(user.id, page.first, page.second, scope) }
        val total = withContext(dispatcher) { favoriteService.count(user.id, scope) }
        call.respondJson(FavoriteTrackPage(tracks.map(CatalogTrack::toResponse), tracks.size, total, page.first, page.second))
    }

    put("/tracks/{id}/favorite") {
        call.updateTrackFavorite(favoriteService, dispatcher, true)
    }
    delete("/tracks/{id}/favorite") {
        call.updateTrackFavorite(favoriteService, dispatcher, false)
    }
}

private suspend fun ApplicationCall.updateTrackFavorite(
    favoriteService: FavoriteService?,
    dispatcher: CoroutineDispatcher,
    favorite: Boolean
) {
    val user = principal<LocalUserPrincipal>() ?: return respond(HttpStatusCode.Unauthorized)
    val favoriteService = favoriteService ?: return respondUnavailable("Favorite storage is not configured")
    val id = parameters["id"]?.toLongOrNull()
    if (id == null || id < 0) {
        return respondInvalidRequest("Track ID must be a non-negative number")
    }
    val updated = withContext(dispatcher) { favoriteService.set(user.id, id, favorite, user.catalogLibraryScope()) }
    if (updated) respond(HttpStatusCode.NoContent) else respond(HttpStatusCode.NotFound)
}
