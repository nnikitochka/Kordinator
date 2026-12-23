package su.nnedition.kord.api.module.favorite

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.FavoriteService
import su.nnedition.kord.api.error.ApiError
import su.nnedition.kord.api.support.decodeKordinatorCatalogId
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.api.support.respondJson

internal fun parsePage(limitValue: String?, offsetValue: String?): Pair<Int, Int>? {
    val limit = limitValue?.toIntOrNull() ?: if (limitValue == null) 50 else null
    val offset = offsetValue?.toIntOrNull() ?: if (offsetValue == null) 0 else null
    if (limit == null || limit !in 1..100 || offset == null || offset < 0) return null
    return limit to offset
}

internal suspend fun ApplicationCall.updateCatalogFavorite(
    favoriteService: FavoriteService?,
    dispatcher: CoroutineDispatcher,
    favorite: Boolean,
    artist: Boolean
) {
    val user = principal<LocalUserPrincipal>() ?: return respond(HttpStatusCode.Unauthorized)
    val favoriteService = favoriteService ?: return respondJson(
        ApiError("unavailable", "Favorite storage is not configured"), HttpStatusCode.ServiceUnavailable,
    )
    val selector = parameters["id"]?.decodeKordinatorCatalogId() ?: return respondJson(ApiError(
        "invalid_request", "Catalog ID is invalid"
    ), HttpStatusCode.BadRequest)

    val saved = try {
        withContext(dispatcher) {
            if (artist) favoriteService.setArtist(user.id, selector.first, selector.second, favorite, user.catalogLibraryScope())
            else favoriteService.setAlbum(user.id, selector.first, selector.second, favorite, user.catalogLibraryScope())
        }
    } catch (failure: IllegalArgumentException) {
        return respondJson(ApiError("invalid_request", failure.message ?: "Catalog favorite is invalid"), HttpStatusCode.BadRequest)
    }
    if (saved) respond(HttpStatusCode.NoContent) else respond(HttpStatusCode.NotFound)
}
