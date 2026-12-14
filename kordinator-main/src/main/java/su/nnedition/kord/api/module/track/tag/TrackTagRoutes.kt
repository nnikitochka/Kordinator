package su.nnedition.kord.api.module.track.tag

import su.nnedition.kord.model.ReleaseDate

import su.nnedition.kord.serialization.KordinatorJson
import kotlinx.serialization.json.*
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.put
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.nnedition.kord.domain.user.User
import su.nnedition.kord.security.CallerContext
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.TagEditService
import su.nnedition.kord.service.TrackTagUpdate
import su.nnedition.kord.api.error.ApiError
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.recordAdminChange
import su.nnedition.kord.api.ApiContext

fun Route.trackTagRoutes(
    tags: TagEditService,
    mediaFiles: MediaFileService,
    mediaFolders: MediaFolderService,
    apiContext: ApiContext,
) {
    val json = KordinatorJson.api

    suspend fun update(call: ApplicationCall) {
        val user = call.principal<LocalUserPrincipal>()
            ?: return call.respond(HttpStatusCode.Unauthorized)
        if (user.role != "ADMIN") {
            call.respondJson(ApiError("forbidden", "Only administrators can edit track tags"), HttpStatusCode.Forbidden)
            return
        }
        val id = call.parameters["id"]?.toIntOrNull()
        if (id == null || id < 0) {
            call.respondJson(ApiError("invalid_request", "Track ID must be a non-negative number"), HttpStatusCode.BadRequest)
            return
        }
        val file = withContext(Dispatchers.IO) { mediaFiles.getMediaFile(id) }
            ?: return call.respond(HttpStatusCode.NotFound)
        if (!file.isFile) {
            call.respondJson(ApiError("invalid_track", "Tags can only be edited on files"), HttpStatusCode.BadRequest)
            return
        }
        val body = call.receiveJsonRequest<JsonObject>("Expected a JSON object") ?: return
        val request = try {
            json.decodeFromJsonElement<EditTrackTagsRequest>(body)
        } catch (_: Exception) {
            call.respondJson(ApiError("invalid_request", "Invalid track tags"), HttpStatusCode.BadRequest)
            return
        }
        val hasDate = body.containsKey("releaseDate")
        val hasYear = body.containsKey("year")
        val date = ReleaseDate.parse(request.releaseDate)
        if (hasDate && (hasYear || body["releaseDate"] != JsonNull &&
                (body["releaseDate"]?.jsonPrimitive?.isString != true || date == null)) ||
            hasYear && body["year"] != JsonNull &&
                ((body["year"]?.jsonPrimitive?.isString != false || body["year"]?.jsonPrimitive?.longOrNull == null) || request.year !in 1..9999) ||
            request.track != null && request.track < 0
        ) {
            call.respondJson(ApiError("invalid_request", "Invalid releaseDate, year, or track number; supply only one date field"), HttpStatusCode.BadRequest)
            return
        }
        val folderIds = withContext(Dispatchers.IO) {
            mediaFolders.getAllMusicFolders(false, false).mapNotNull { it.id }.toSet()
        }
        val context = CallerContext(user.username, setOf(User.Role.ADMIN), folderIds, true)
        val beforeValues = withContext(Dispatchers.IO) { tags.readTagSnapshot(id) } ?: tagValues(file)
        val result = withContext(Dispatchers.IO) {
            tags.setTags(
                TrackTagUpdate(
                    id, request.track, request.artist, request.album, request.title, request.year, request.genre,
                    if (hasDate) date?.toString() else request.year?.toString(), hasDate || hasYear,
                    body.keys, request.albumArtist,
                ),
                context,
            )
        }
        if (result == "UPDATED" || result == "SKIPPED") {
            if (result == "UPDATED") {
                val afterMetadata = withContext(Dispatchers.IO) { mediaFiles.getMediaFile(id) }
                val afterValues = withContext(Dispatchers.IO) { tags.readTagSnapshot(id) }
                    ?: afterMetadata?.let(::tagValues)
                val details = afterValues?.let { tagValueChanges(body.keys, beforeValues, it) }.orEmpty()
                apiContext.recordAdminChange(
                    user, "metadata", "tags_updated", "track", id.toString(), file.name,
                    details = details,
                )
            }
            call.respondJson(EditTrackTagsResponse(result))
        } else {
            if (!result.startsWith("Tag editing of ")) {
                apiContext.recordAdminChange(
                    user, "metadata", "tags_update_failed", "track", id.toString(), file.name,
                    details = mapOf("reason" to "write_failed"),
                    result = su.nnedition.kord.audit.AuditResult.FAILURE,
                )
            }
            call.respondJson(ApiError("tag_edit_failed", result), HttpStatusCode.UnprocessableEntity)
        }
    }

    put("/tracks/{id}/tags") { update(call) }
}

private fun tagValues(file: su.nnedition.kord.domain.MediaFile): Map<String, Any?> = mapOf(
    "year" to file.year,
    "releaseDate" to file.releaseDate?.toString(),
    "albumArtist" to file.albumArtist,
    "artist" to file.artist,
    "album" to file.albumName,
    "title" to file.title,
    "track" to file.trackNumber,
    "genre" to file.genre,
)

private fun tagValueChanges(fields: Set<String>, before: Map<String, Any?>, after: Map<String, Any?>): Map<String, String> {
    val requestedFields = fields.intersect(before.keys)
    return buildMap {
        requestedFields.sorted().forEach { field ->
            val oldValue = before[field]
            val newValue = after[field]
            if (oldValue != newValue) {
                put("$field.before", auditTagValue(oldValue))
                put("$field.after", auditTagValue(newValue))
            }
        }
    }
}

private fun auditTagValue(value: Any?): String = value?.toString()?.take(512) ?: "<absent>"
