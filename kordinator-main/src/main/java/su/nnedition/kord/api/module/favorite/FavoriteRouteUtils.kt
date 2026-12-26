package su.nnedition.kord.api.module.favorite

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.FavoriteService
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.support.decodeKordinatorCatalogId
import su.nnedition.kord.api.support.catalogLibraryScope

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
    val favoriteService = favoriteService ?: return respondUnavailable("Favorite storage is not configured")
    val selector = parameters["id"]?.decodeKordinatorCatalogId() ?: return respondInvalidRequest(
        "Catalog ID is invalid",
    )

    val saved = try {
        withContext(dispatcher) {
            if (artist) favoriteService.setArtist(user.id, selector.first, selector.second, favorite, user.catalogLibraryScope())
            else favoriteService.setAlbum(user.id, selector.first, selector.second, favorite, user.catalogLibraryScope())
        }
    } catch (failure: IllegalArgumentException) {
        return respondInvalidRequest(failure.message ?: "Catalog favorite is invalid")
    }
    if (saved) respond(HttpStatusCode.NoContent) else respond(HttpStatusCode.NotFound)
}
