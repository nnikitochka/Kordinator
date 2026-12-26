package su.nnedition.kord.api.module.artwork

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.error.respondError
import su.nnedition.kord.api.error.respondForbidden
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.toResponse
import su.nnedition.kord.api.support.recordAdminChange

fun Route.artworkRoutes(
    context: ApiContext,
) {
    get("/artwork/search") {
        if (call.principal<LocalUserPrincipal>() == null) return@get call.respond(HttpStatusCode.Unauthorized)
        val service = context.catalog.artworkSearch
                ?: return@get call.respondUnavailable("Artwork search is not configured")
        val artist = call.request.queryParameters["artist"]?.takeIf(String::isNotBlank)
        val album = call.request.queryParameters["album"]?.takeIf(String::isNotBlank)
        if ((artist == null && album == null) || (artist?.length ?: 0) > 200 || (album?.length ?: 0) > 200) {
            return@get call.respondInvalidRequest("Artist or album is required; each must be at most 200 characters")
        }
        val matches = withContext(Dispatchers.IO) { service.search(artist, album) }
        call.respondJson(matches.map { it.toResponse() })
    }
    put("/library/directories/{id}/artwork/from-search") {
        val actor = call.principal<LocalUserPrincipal>()
                ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            return@put call.respondForbidden("Administrator role required")
        }
        val searchService = context.catalog.artworkSearch
                ?: return@put call.respondUnavailable("Artwork search is not configured")
        val managementService = context.catalog.artworkManagement
                ?: return@put call.respondUnavailable("Artwork storage is not configured")
        val id = call.parameters["id"]?.toIntOrNull()?.takeIf { it > 0 }
                ?: return@put call.respondInvalidRequest("Directory ID must be a positive number")
        val selection = call.receiveJsonRequest<ArtworkSelectionRequest>("Artwork selection is required") ?: return@put
        val bytes = try {
            withContext(Dispatchers.IO) {
                searchService.downloadSelectedArtwork(selection.artist, selection.album, selection.imageUrl)
            }
        } catch (failure: IllegalArgumentException) {
            return@put call.respondError("invalid_artwork", failure.message ?: "Artwork selection is invalid", HttpStatusCode.BadRequest)
        } catch (_: Exception) {
            return@put call.respondError("artwork_download_failed", "Artwork could not be downloaded", HttpStatusCode.BadGateway)
        }
        try {
            val stored = withContext(Dispatchers.IO) { managementService.setDirectoryArtwork(id, bytes) }
            context.recordAdminChange(actor, "artwork", "directory_updated", "directory", id.toString(), details = mapOf("contentType" to stored.contentType, "sizeBytes" to stored.sizeBytes.toString()))
            call.respondJson(
                DirectoryArtworkResponse(
                    id,
                    stored.relativePath,
                    stored.contentType,
                    stored.sizeBytes
                )
            )
        } catch (failure: IllegalArgumentException) {
            call.respondError("invalid_artwork", failure.message ?: "Artwork selection is invalid", HttpStatusCode.BadRequest)
        } catch (_: Exception) {
            context.recordAdminChange(actor, "artwork", "directory_update_failed", "directory", id.toString(), result = su.nnedition.kord.audit.AuditResult.FAILURE, details = mapOf("reason" to "write_failed"))
            call.respondError("artwork_write_failed", "Artwork could not be stored", HttpStatusCode.UnprocessableEntity)
        }
    }
    put("/tracks/{id}/artwork/embed") {
        val actor = call.principal<LocalUserPrincipal>()
            ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") return@put call.respondForbidden("Administrator role required")
        val managementService = context.catalog.artworkManagement
            ?: return@put call.respondUnavailable("Artwork storage is not configured")
        val id = call.parameters["id"]?.toIntOrNull()?.takeIf { it > 0 }
            ?: return@put call.respondInvalidRequest("Track ID must be a positive number")
        val contentType = call.request.headers[HttpHeaders.ContentType]
        if (contentType != null && !contentType.substringBefore(';').startsWith("image/", ignoreCase = true)) {
            return@put call.respondError("invalid_artwork", "Request body must be an image", HttpStatusCode.UnsupportedMediaType)
        }
        val bytes = withContext(Dispatchers.IO) { call.receiveChannel().toInputStream().use { it.readNBytes(20 * 1024 * 1024 + 1) } }
        if (bytes.size > 20 * 1024 * 1024) return@put call.respondError("artwork_too_large", "Artwork must not exceed 20 MiB", HttpStatusCode.PayloadTooLarge)
        try {
            val result = withContext(Dispatchers.IO) { managementService.setTrackEmbeddedArtwork(id, bytes) }
            context.recordAdminChange(actor, "artwork", "track_embedded", "track", id.toString())
            call.respondJson(result.toResponse())
        } catch (failure: IllegalArgumentException) {
            val missingTrack = failure.message == "Audio track does not exist" || failure.message == "Library does not exist"
            call.respondError(
                if (missingTrack) "not_found" else "invalid_artwork",
                failure.message ?: "Artwork is invalid",
                if (missingTrack) HttpStatusCode.NotFound else HttpStatusCode.BadRequest,
            )
        } catch (_: Exception) {
            context.recordAdminChange(actor, "artwork", "track_embed_failed", "track", id.toString(), result = su.nnedition.kord.audit.AuditResult.FAILURE, details = mapOf("reason" to "write_failed"))
            call.respondError("artwork_embed_failed", "Artwork could not be embedded", HttpStatusCode.UnprocessableEntity)
        }
    }
    put("/library/directories/{id}/artwork") {
        val actor = call.principal<LocalUserPrincipal>()
                ?: return@put call.respond(HttpStatusCode.Unauthorized)
        if (actor.role != "ADMIN") {
            return@put call.respondForbidden("Administrator role required")
        }
        val service = context.catalog.artworkManagement
                ?: return@put call.respondUnavailable("Artwork storage is not configured")
        val id = call.parameters["id"]?.toIntOrNull()?.takeIf { it > 0 }
                ?: return@put call.respondInvalidRequest("Directory ID must be a positive number")
        val contentType = call.request.headers[HttpHeaders.ContentType]
        if (contentType != null && !contentType.substringBefore(';').startsWith("image/", ignoreCase = true)) {
            return@put call.respondError("invalid_artwork", "Request body must be an image", HttpStatusCode.UnsupportedMediaType)
        }
        val bytes = withContext(Dispatchers.IO) { call.receiveChannel().toInputStream().use { it.readNBytes(20 * 1024 * 1024 + 1) } }
        if (bytes.size > 20 * 1024 * 1024) {
            return@put call.respondError("artwork_too_large", "Artwork must not exceed 20 MiB", HttpStatusCode.PayloadTooLarge)
        }
        try {
            val stored = withContext(Dispatchers.IO) { service.setDirectoryArtwork(id, bytes) }
            context.recordAdminChange(actor, "artwork", "directory_updated", "directory", id.toString(), details = mapOf("contentType" to stored.contentType, "sizeBytes" to stored.sizeBytes.toString()))
            call.respondJson(
                DirectoryArtworkResponse(
                    id,
                    stored.relativePath,
                    stored.contentType,
                    stored.sizeBytes
                )
            )
        } catch (failure: IllegalArgumentException) {
            val missingDirectory = failure.message == "Directory does not exist" || failure.message == "Library does not exist"
            call.respondError(
                if (missingDirectory) "not_found" else "invalid_artwork",
                failure.message ?: "Artwork is invalid",
                if (missingDirectory) HttpStatusCode.NotFound else HttpStatusCode.BadRequest,
            )
        } catch (_: Exception) {
            context.recordAdminChange(actor, "artwork", "directory_update_failed", "directory", id.toString(), result = su.nnedition.kord.audit.AuditResult.FAILURE, details = mapOf("reason" to "write_failed"))
            call.respondError("artwork_write_failed", "Artwork could not be stored", HttpStatusCode.UnprocessableEntity)
        }
    }
}
