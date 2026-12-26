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
import su.nnedition.kord.api.support.decodeAlbumId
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
    val id = parameters["id"]
    val scope = user.catalogLibraryScope()
    val saved = try {
        if (artist) {
            val selector = id?.decodeKordinatorCatalogId() ?: return respondInvalidRequest("Artist ID is invalid")
            withContext(dispatcher) { favoriteService.setArtist(user.id, selector.first, selector.second, favorite, scope) }
        } else {
            val albumId = id?.decodeAlbumId() ?: return respondInvalidRequest("Album ID is invalid")
            withContext(dispatcher) { favoriteService.setAlbum(user.id, albumId, favorite, scope) }
        }
    } catch (failure: IllegalArgumentException) {
        return respondInvalidRequest(failure.message ?: "Catalog favorite is invalid")
    }
    if (saved) respond(HttpStatusCode.NoContent) else respond(HttpStatusCode.NotFound)
}
