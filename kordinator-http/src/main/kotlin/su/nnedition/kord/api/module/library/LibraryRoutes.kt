package su.nnedition.kord.api.module.library

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.json.Json
import su.nnedition.kord.api.error.respondErrorJson
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService

fun Route.libraryRoutes(
    mediaFileService: MediaFileService,
    mediaFolderService: MediaFolderService,
    currentUser: (ApplicationCall) -> LocalUserPrincipal?,
    json: Json,
    apiPrefix: String = "/api/v1",
) {
    fun accessibleFolders(user: LocalUserPrincipal): List<MusicFolder> {
        val scope = user.catalogLibraryScope()
        return mediaFolderService.getAllMusicFolders(false, false).filter { folder ->
            scope == null || folder.id?.toLong()?.let { it in scope } == true
        }
    }

    fun positiveId(value: String?): Int? = value?.toIntOrNull()?.takeIf { it > 0 }

    suspend fun invalidRequest(call: ApplicationCall, json: Json, message: String) {
        call.respondErrorJson("invalid_request", message, HttpStatusCode.BadRequest, json)
    }

    fun MediaFile.toKordinatorEntry() = KordinatorLibraryEntry(
        id = requireNotNull(id),
        type = if (isDirectory) "directory" else "track",
        name = name,
        artist = if (isDirectory) null else artist,
        album = if (isDirectory) null else albumName,
        durationSeconds = if (isDirectory) null else duration?.toInt() ?: 0,
        format = if (isDirectory) null else format,
    )

    suspend fun respondDirectory(
        call: ApplicationCall,
        directory: MediaFile,
        name: String,
        root: Boolean,
        json: Json,
    ) {
        val offsetValue = call.request.queryParameters["offset"]
        val limitValue = call.request.queryParameters["limit"]
        val offset = offsetValue?.toIntOrNull() ?: if (offsetValue == null) 0 else null
        val limit = limitValue?.toIntOrNull() ?: if (limitValue == null) 100 else null
        if (offset == null || limit == null || offset < 0 || limit !in 1..200) {
            invalidRequest(call, json, "Offset must be non-negative and limit must be between 1 and 200")
            return
        }

        val folderId = requireNotNull(directory.folderId)
        val children = mediaFileService.getChildrenOf(directory, true, true, true)
        .asSequence()
        .filter { it.folderId == folderId }
        .filter { it.isDirectory || it.isAudio }
        .toList()
        val page = children.drop(offset).take(limit + 1)
        val hasMore = page.size > limit
        val entries = page.take(limit).map { it.toKordinatorEntry() }
        val parentId = if (root) null else mediaFileService.getParentOf(directory)?.id
        val response = KordinatorDirectoryContents(
            id = requireNotNull(directory.id),
            name = name,
            folderId = folderId,
            parentId = parentId,
            offset = offset,
            limit = limit,
            hasMore = hasMore,
            entries = entries,
        )
        call.respondText(json.encodeToString(response), ContentType.Application.Json)
    }

    get("$apiPrefix/library/folders") {
        val user = currentUser(call)
        if (user == null) {
            call.respond(HttpStatusCode.Unauthorized)
            return@get
        }
        val folders = accessibleFolders(user)
        .map { KordinatorLibraryFolder(requireNotNull(it.id), it.name) }
        call.respondText(json.encodeToString(folders), ContentType.Application.Json)
    }

    get("$apiPrefix/library/folders/{id}") {
        val user = currentUser(call)
        if (user == null) {
            call.respond(HttpStatusCode.Unauthorized)
            return@get
        }
        val id = positiveId(call.parameters["id"])
        if (id == null) {
            invalidRequest(call, json, "Music folder ID must be a positive number")
            return@get
        }
        val folder = accessibleFolders(user).firstOrNull { it.id == id }
        if (folder == null) {
            call.respond(HttpStatusCode.NotFound)
            return@get
        }
        val rootDirectory = mediaFileService.getMediaFile("", id)
        if (rootDirectory == null || !rootDirectory.isDirectory) {
            call.respond(HttpStatusCode.NotFound)
            return@get
        }
        respondDirectory(call, rootDirectory, folder.name, true, json)
    }

    get("$apiPrefix/library/directories/{id}") {
        val user = currentUser(call)
        if (user == null) {
            call.respond(HttpStatusCode.Unauthorized)
            return@get
        }
        val id = positiveId(call.parameters["id"])
        if (id == null) {
            invalidRequest(call, json, "Directory ID must be a positive number")
            return@get
        }
        val directory = mediaFileService.getMediaFile(id)
        if (directory == null || !directory.isDirectory) {
            call.respond(HttpStatusCode.NotFound)
            return@get
        }
        val folderId = directory.folderId
        if (folderId == null || accessibleFolders(user).none { it.id == folderId }) {
            call.respond(HttpStatusCode.NotFound)
            return@get
        }
        respondDirectory(call, directory, directory.name, false, json)
    }
}
