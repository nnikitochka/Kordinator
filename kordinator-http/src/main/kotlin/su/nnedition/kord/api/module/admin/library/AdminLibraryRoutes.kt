package su.nnedition.kord.api.module.admin.library

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.authDispatcher
import su.nnedition.kord.api.error.respondError
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.module.admin.AdminRoutes
import su.nnedition.kord.api.scanDispatcher
import su.nnedition.kord.api.support.launchLibraryScan
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.recordAdminChange
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.toLibraryResponse
import su.nnedition.kord.api.support.toResponse
import su.nnedition.kord.domain.metadata.MetadataIssueType
import su.nnedition.kord.service.library.LibraryAdministrationService.UpdateException
import su.nnedition.kord.service.library.LibraryAdministrationService.UpdateFailure

internal fun AdminRoutes.adminLibraryRoutes(
    context: ApiContext,
    scanScope: CoroutineScope?,
) {

    get("/metadata-issues") {
        val metadataIssueService = context.library.metadataIssues
        if (metadataIssueService == null) {
            call.respondUnavailable("Metadata issue scanner is not configured")
            return@get
        }
        val rawLimit = call.request.queryParameters["limit"]
        val limit = rawLimit?.toIntOrNull() ?: if (rawLimit == null) 50 else null
        val rawOffset = call.request.queryParameters["offset"]
        val offset = rawOffset?.toIntOrNull() ?: if (rawOffset == null) 0 else null
        val rawLibraryId = call.request.queryParameters["libraryId"]
        val libraryId = rawLibraryId?.toIntOrNull() ?: if (rawLibraryId == null) null else -1
        val rawType = call.request.queryParameters["type"]
        val type = rawType?.let { raw -> MetadataIssueType.entries.firstOrNull { it.name == raw } }
        if (limit == null || limit !in 1..100 || offset == null || offset < 0 || libraryId == -1 || (rawType != null && type == null)) {
            call.respondInvalidRequest("Invalid libraryId, type, limit, or offset")
            return@get
        }
        val page = withContext(scanDispatcher) { metadataIssueService.findIssues(libraryId, type, limit, offset) }
        call.respondJson(page.toResponse())
    }
    get("/libraries") {
        val folders = context.library.folders?.let { service ->
            withContext(authDispatcher) {
                service.getAllMusicFolders(true, true)
                    .sortedBy { it.id }
                    .map { folder ->
                        val trackCount = folder.id?.let { id -> context.library.catalog?.audioTrackCount(id) }
                        folder.toLibraryResponse().copy(trackCount = trackCount)
                    }
            }
        }.orEmpty()
        call.respondJson(folders)
    }
    put("/libraries/{id}") { actor ->
        val libraries = context.libraryAdministration
        if (libraries == null) {
            call.respondUnavailable("Music folder storage is not configured")
            return@put
        }
        val libraryId = call.parameters["id"]?.toIntOrNull()
        if (libraryId == null || libraryId < 0) {
            call.respondInvalidRequest("Library ID must be a non-negative number")
            return@put
        }
        val request = call.receiveJsonRequest<UpdateLibraryRequest>("Expected a name") ?: return@put
        val update = try {
            withContext(authDispatcher) { libraries.renameOrMove(libraryId, request.name, request.path) }
        } catch (failure: UpdateException) {
            return@put call.respondLibraryFailure(failure)
        } catch (failure: IllegalArgumentException) {
            return@put call.respondError(
                "invalid_library",
                failure.message ?: "Library update is invalid",
                HttpStatusCode.BadRequest,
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
    delete("/libraries/{id}") { actor ->
        val libraries = context.libraryAdministration
        if (libraries == null) {
            call.respondUnavailable("Music folder storage is not configured")
            return@delete
        }
        val libraryId = call.parameters["id"]?.toIntOrNull()
        if (libraryId == null || libraryId < 0) {
            call.respondInvalidRequest("Library ID must be a non-negative number")
            return@delete
        }
        val deleted = withContext(authDispatcher) { libraries.delete(libraryId) }
        if (!deleted) {
            call.respondError("library_not_found", "Library does not exist", HttpStatusCode.NotFound)
            return@delete
        }
        context.recordAdminChange(actor, "library", "deleted", "library", libraryId.toString())
        call.respond(HttpStatusCode.NoContent)
    }
    post("/libraries") { actor ->
        val libraries = context.libraryAdministration
        if (libraries == null) {
            call.respondUnavailable("Music folder storage is not configured")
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
    respondError(code, requireNotNull(failure.message), status)
}
