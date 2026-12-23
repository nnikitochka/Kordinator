package su.nnedition.kord.api.module.admin.library

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import kotlinx.coroutines.withContext
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.LibraryAdministrationService.UpdateException
import su.nnedition.kord.service.LibraryAdministrationService.UpdateFailure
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
                        val trackCount = folder.id?.let { id -> context.mediaFileDao?.getAudioTrackCount(id) }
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
        val folderService = context.mediaFolderService
        if (folderService == null) {
            call.respondJson(ApiError("unavailable", "Music folder storage is not configured"), HttpStatusCode.ServiceUnavailable)
            return@put
        }
        val libraryId = call.parameters["id"]?.toIntOrNull()
        if (libraryId == null || libraryId < 0) {
            call.respondJson(ApiError("invalid_request", "Library ID must be a non-negative number"), HttpStatusCode.BadRequest)
            return@put
        }
        val request = call.receiveJsonRequest<UpdateLibraryRequest>("Expected a name") ?: return@put
        val normalizedName = request.name.trim()
        if (normalizedName.isEmpty() || normalizedName.length > 120) {
            call.respondJson(ApiError("invalid_library", "Library name must contain 1 to 120 characters"), HttpStatusCode.BadRequest)
            return@put
        }
        val folders = withContext(authDispatcher) { folderService.getAllMusicFolders(true, true, true) }
        if (folders.none { it.id == libraryId }) {
            call.respondJson(ApiError("library_not_found", "Library does not exist"), HttpStatusCode.NotFound)
            return@put
        }
        if (folders.any { it.id != libraryId && it.name.equals(normalizedName, ignoreCase = true) }) {
            call.respondJson(ApiError("library_exists", "A library with that name already exists"), HttpStatusCode.Conflict)
            return@put
        }
        val updatedPath = request.path?.let { suppliedPath ->
            if (suppliedPath.isBlank()) {
                call.respondJson(ApiError("invalid_library", "Library path must not be blank"), HttpStatusCode.BadRequest)
                return@put
            }
            try {
                Path.of(suppliedPath).toRealPath().also { path ->
                    if (!Files.isDirectory(path) || !Files.isReadable(path)) {
                        throw IllegalArgumentException("Library path must be a readable directory")
                    }
                }
            } catch (_: Exception) {
                call.respondJson(ApiError("invalid_library", "Library path is not an accessible directory"), HttpStatusCode.BadRequest)
                return@put
            }
        }
        val update = try {
            withContext(authDispatcher) {
                requireNotNull(context.libraryAdministration).renameOrMove(libraryId, normalizedName, updatedPath)
            }
        } catch (failure: UpdateException) {
            val (code, status) = when (failure.failure) {
                UpdateFailure.NOT_FOUND -> "library_not_found" to HttpStatusCode.NotFound
                UpdateFailure.SCAN_REQUIRED -> "unavailable" to HttpStatusCode.ServiceUnavailable
                UpdateFailure.SCAN_IN_PROGRESS -> "scan_in_progress" to HttpStatusCode.Conflict
                UpdateFailure.SCAN_UNAVAILABLE -> "scan_unavailable" to HttpStatusCode.Conflict
            }
            call.respondJson(ApiError(code, requireNotNull(failure.message)), status)
            return@put
        } catch (failure: IllegalArgumentException) {
            val overlap = failure.message?.contains("overlap", ignoreCase = true) == true
            call.respondJson(
                ApiError(
                    if (overlap) "library_exists" else "invalid_library",
                    failure.message ?: "Library update is invalid",
                ),
                if (overlap) HttpStatusCode.Conflict else HttpStatusCode.BadRequest,
            )
            return@put
        }
        update.scan?.let { context.launchLibraryScan(actor, it) }
        if (update.nameChanged || update.pathChanged) {
            context.recordAdminChange(
                actor, "library", "updated", "library", libraryId.toString(), normalizedName,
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
        val folderService = context.mediaFolderService
        if (folderService == null) {
            call.respondJson(ApiError("unavailable", "Music folder storage is not configured"), HttpStatusCode.ServiceUnavailable)
            return@post
        }
        val request = call.receiveJsonRequest<CreateLibraryRequest>("Expected name and path") ?: return@post
        val normalizedName = request.name.trim()
        if (normalizedName.isEmpty() || normalizedName.length > 120 || request.path.isBlank()) {
            call.respondJson(ApiError("invalid_library", "Library name and path are required"), HttpStatusCode.BadRequest)
            return@post
        }
        val path = try {
            Path.of(request.path).toRealPath()
        } catch (_: Exception) {
            call.respondJson(ApiError("invalid_library", "Library path is not accessible"), HttpStatusCode.BadRequest)
            return@post
        }
        if (!Files.isDirectory(path) || !Files.isReadable(path)) {
            call.respondJson(ApiError("invalid_library", "Library path must be a readable directory"), HttpStatusCode.BadRequest)
            return@post
        }
        val existingFolders = withContext(authDispatcher) { folderService.getAllMusicFolders(true, true, true) }
        if (existingFolders.any { it.name.equals(normalizedName, ignoreCase = true) }) {
            call.respondJson(ApiError("library_exists", "A library with that name already exists"), HttpStatusCode.Conflict)
            return@post
        }
        val folder = MusicFolder(null, path, normalizedName, MusicFolder.Type.MEDIA, true, Instant.now())
        try {
            withContext(authDispatcher) {
                requireNotNull(context.libraryAdministration).create(folder)
            }
            context.recordAdminChange(actor, "library", "created", "library", folder.id?.toString(), normalizedName, details = emptyMap())
            call.respondJson(folder.toLibraryResponse(), HttpStatusCode.Created)
        } catch (failure: IllegalArgumentException) {
            val overlap = failure.message?.contains("overlap", ignoreCase = true) == true
            call.respondJson(
                ApiError(
                    if (overlap) "library_exists" else "invalid_library",
                    if (overlap) "Library path overlaps an existing music folder" else "Library path is invalid"
                ),
                if (overlap) HttpStatusCode.Conflict else HttpStatusCode.BadRequest,
            )
        }
    }
}
