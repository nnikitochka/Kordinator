package su.nnedition.kord.api.module.admin.user

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.module.admin.AdminRoutes
import su.nnedition.kord.api.error.respondError
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.authDispatcher
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.recordAdminChange

internal fun AdminRoutes.adminUserLibrariesRoutes(
    context: ApiContext,
) {
    val authService = requireNotNull(context.accounts.auth)
    get("/users/{id}/libraries") {
        val targetId = call.parameters["id"]?.toLongOrNull()
        if (targetId == null) {
            call.respondInvalidRequest("User ID must be a number")
            return@get
        }
        val libraries = withContext(authDispatcher) { authService.allowedLibraries(targetId) }
        if (libraries == null) call.respondError("user_not_found", "User does not exist", HttpStatusCode.NotFound)
        else call.respondJson(libraries.sorted())
    }
    put("/users/{id}/libraries") { actor ->
        val targetId = call.parameters["id"]?.toLongOrNull()
        if (targetId == null) {
            call.respondInvalidRequest("User ID must be a number")
            return@put
        }
        val request = call.receiveJsonRequest<SetUserLibrariesRequest>("Expected a libraryIds array") ?: return@put
        val validLibraryIds = context.library.folders?.let { service ->
            withContext(authDispatcher) { service.getAllMusicFolders(true, true, true) }
            .mapNotNull { it.id?.toLong() }.toSet()
        }.orEmpty()
        if (!validLibraryIds.containsAll(request.libraryIds)) {
            call.respondError("invalid_library", "One or more libraries do not exist", HttpStatusCode.BadRequest)
            return@put
        }
        val previousLibraries = withContext(authDispatcher) { authService.allowedLibraries(targetId) }
        val updated = withContext(authDispatcher) {
            authService.setAllowedLibraries(targetId, request.libraryIds)
        }
        if (updated) {
            if (previousLibraries != null && previousLibraries != request.libraryIds) {
                context.recordAdminChange(actor, "access", "user_libraries_changed", "user", targetId.toString(), details = mapOf("libraryIds" to request.libraryIds.sorted().joinToString(",")))
            }
            call.respond(HttpStatusCode.NoContent)
        } else {
            call.respondError("user_not_found", "User does not exist", HttpStatusCode.NotFound)
        }
    }
}
