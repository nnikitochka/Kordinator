package su.nnedition.kord.api.module.admin.library

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.application.ApplicationCall
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withContext
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.library.LibraryAdministrationService.UpdateException
import su.nnedition.kord.service.library.LibraryAdministrationService.UpdateFailure
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.error.ApiError
import su.nnedition.kord.api.authDispatcher
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.launchLibraryScan
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.recordAdminChange
import su.nnedition.kord.api.support.toLibraryResponse

fun Route.adminLibraryRoutes(
    context: ApiContext,
    scanScope: CoroutineScope?,
) {

    get("/admin/libraries") {
        val actor = call.principal<LocalUserPrincipal>()
            ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@get
        }
        val folders = context.mediaFolderService?.let { service ->
            withContext(authDispatcher) {
                service.getAllMusicFolders(true, true)
                    .sortedBy { it.id }
                    .map { folder ->
                        val trackCount = folder.id?.let { id -> context.libraryCatalog?.audioTrackCount(id) }
                        folder.toLibraryResponse().copy(trackCount = trackCount)
                    }
            }
        }.orEmpty()
        call.respondJson(folders)
    }
    put("/admin/libraries/{id}") {
        val actor = call.principal<LocalUserPrincipal>()
            ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@put
        }
        val libraries = context.libraryAdministration
        if (libraries == null) {
            call.respondJson(ApiError("unavailable", "Music folder storage is not configured"), HttpStatusCode.ServiceUnavailable)
            return@put
        }
        val libraryId = call.parameters["id"]?.toIntOrNull()
        if (libraryId == null || libraryId < 0) {
            call.respondJson(ApiError("invalid_request", "Library ID must be a non-negative number"), HttpStatusCode.BadRequest)
            return@put
        }
        val request = call.receiveJsonRequest<UpdateLibraryRequest>("Expected a name") ?: return@put
        val update = try {
            withContext(authDispatcher) { libraries.renameOrMove(libraryId, request.name, request.path) }
        } catch (failure: UpdateException) {
            return@put call.respondLibraryFailure(failure)
        } catch (failure: IllegalArgumentException) {
            return@put call.respondJson(
                ApiError("invalid_library", failure.message ?: "Library update is invalid"), HttpStatusCode.BadRequest,
            )
        }
        update.scan?.let { context.launchLibraryScan(scanScope, actor, it) }
        if (update.nameChanged || update.pathChanged) {
            context.recordAdminChange(
                actor, "library", "updated", "library", libraryId.toString(), update.folder.name,
                details = mapOf("pathChanged" to update.pathChanged.toString()),
            )
        }
        call.respondJson(
            update.folder.toLibraryResponse(update.scan?.id),
            if (update.pathChanged) HttpStatusCode.Accepted else HttpStatusCode.OK,
        )
    }
    delete("/admin/libraries/{id}") {
        val actor = call.principal<LocalUserPrincipal>()
            ?: return@delete call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@delete
        }
        val libraries = context.libraryAdministration
        if (libraries == null) {
            call.respondJson(ApiError("unavailable", "Music folder storage is not configured"), HttpStatusCode.ServiceUnavailable)
            return@delete
        }
        val libraryId = call.parameters["id"]?.toIntOrNull()
        if (libraryId == null || libraryId < 0) {
            call.respondJson(ApiError("invalid_request", "Library ID must be a non-negative number"), HttpStatusCode.BadRequest)
            return@delete
        }
        val deleted = withContext(authDispatcher) { libraries.delete(libraryId) }
        if (!deleted) {
            call.respondJson(ApiError("library_not_found", "Library does not exist"), HttpStatusCode.NotFound)
            return@delete
        }
        context.recordAdminChange(actor, "library", "deleted", "library", libraryId.toString())
        call.respond(HttpStatusCode.NoContent)
    }
    post("/admin/libraries") {
        val actor = call.principal<LocalUserPrincipal>()
            ?: return@post call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Administrator role required"), HttpStatusCode.Forbidden)
            return@post
        }
        val libraries = context.libraryAdministration
        if (libraries == null) {
            call.respondJson(ApiError("unavailable", "Music folder storage is not configured"), HttpStatusCode.ServiceUnavailable)
            return@post
        }
        val request = call.receiveJsonRequest<CreateLibraryRequest>("Expected name and path") ?: return@post
        val folder = try {
            withContext(authDispatcher) { libraries.create(request.name, request.path) }
        } catch (failure: UpdateException) {
            return@post call.respondLibraryFailure(failure)
        }
        context.recordAdminChange(actor, "library", "created", "library", folder.id?.toString(), folder.name, details = emptyMap())
        call.respondJson(folder.toLibraryResponse(), HttpStatusCode.Created)
    }
}

private suspend fun ApplicationCall.respondLibraryFailure(failure: UpdateException) {
    val (code, status) = when (failure.failure) {
        UpdateFailure.INVALID -> "invalid_library" to HttpStatusCode.BadRequest
        UpdateFailure.EXISTS -> "library_exists" to HttpStatusCode.Conflict
        UpdateFailure.NOT_FOUND -> "library_not_found" to HttpStatusCode.NotFound
        UpdateFailure.SCAN_REQUIRED -> "unavailable" to HttpStatusCode.ServiceUnavailable
        UpdateFailure.SCAN_IN_PROGRESS -> "scan_in_progress" to HttpStatusCode.Conflict
        UpdateFailure.SCAN_UNAVAILABLE -> "scan_unavailable" to HttpStatusCode.Conflict
    }
    respondJson(ApiError(code, requireNotNull(failure.message)), status)
}
