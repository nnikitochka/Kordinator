package su.nnedition.kord.api.module.video.playback

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.VideoPlaybackSessionService
import su.nnedition.kord.service.UserTransferStatisticsService
import su.nnedition.kord.domain.user.TransferKind
import su.nnedition.kord.api.error.ApiError
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson

fun Route.videoPlaybackRoutes(
    mediaFiles: MediaFileService,
    playback: VideoPlaybackSessionService,
    transferStatistics: UserTransferStatisticsService? = null,
) {
    fun LocalUserPrincipal.libraryScope(): Set<Long>? = if (role == "ADMIN") null else allowedLibraryIds

    fun su.nnedition.kord.domain.MediaFile?.isAccessibleVideo(user: LocalUserPrincipal): Boolean {
        if (this == null || !isVideo || !isPresent) return false
        val allowed = user.libraryScope()
        return allowed == null || folderId!!.toLong() in allowed
    }

    route("/videos/{videoId}/playback-sessions") {
        post {
            val user = call.principal<LocalUserPrincipal>() ?: return@post call.respond(HttpStatusCode.Unauthorized)
            val id = call.parameters["videoId"]?.toIntOrNull()?.takeIf { it >= 0 }
                ?: return@post call.respondJson(
                ApiError(
                    "invalid_request",
                    "Video ID must be a non-negative integer"
                ), HttpStatusCode.BadRequest)
            val file = withContext(Dispatchers.IO) { mediaFiles.getMediaFile(id) }
            if (!file.isAccessibleVideo(user)) return@post call.respond(HttpStatusCode.NotFound)
            val request = call.receiveJsonRequest<CreateVideoPlaybackRequest>("Expected video playback settings as JSON") ?: return@post
            try {
                val session = playback.create(user.id, file!!, request.bitrateKbps, request.width, request.height, request.audioTrack)
                call.respondJson(session, HttpStatusCode.Created)
            } catch (failure: IllegalArgumentException) {
                call.respondJson(ApiError("invalid_request", failure.message ?: "Invalid playback settings"), HttpStatusCode.BadRequest)
            }
        }
        get("/{sessionId}/playlist.m3u8") {
            val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
            val id = call.parameters["videoId"]?.toIntOrNull() ?: return@get call.respond(HttpStatusCode.NotFound)
            val sessionId = call.parameters["sessionId"] ?: return@get call.respond(HttpStatusCode.NotFound)
            val video = withContext(Dispatchers.IO) { mediaFiles.getMediaFile(id) }
            if (!video.isAccessibleVideo(user)) return@get call.respond(HttpStatusCode.NotFound)
            val playlist = playback.playlist(user.id, sessionId, user.libraryScope()) ?: return@get call.respond(HttpStatusCode.NotFound)
            if (playlist.first.videoId != id) return@get call.respond(HttpStatusCode.NotFound)
            call.response.headers.append("Cache-Control", "no-store")
            call.respondText(playlist.second, ContentType.parse("application/vnd.apple.mpegurl"))
        }
        get("/{sessionId}/segments/{index}.ts") {
            val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
            val id = call.parameters["videoId"]?.toIntOrNull() ?: return@get call.respond(HttpStatusCode.NotFound)
            val sessionId = call.parameters["sessionId"] ?: return@get call.respond(HttpStatusCode.NotFound)
            val index = call.parameters["index"]?.toIntOrNull()
                ?: return@get call.respondJson(
                ApiError(
                    "invalid_request",
                    "Segment index must be a non-negative integer"
                ), HttpStatusCode.BadRequest)
            val video = withContext(Dispatchers.IO) { mediaFiles.getMediaFile(id) }
            if (!video.isAccessibleVideo(user)) return@get call.respond(HttpStatusCode.NotFound)
            val session = playback.playlist(user.id, sessionId, user.libraryScope())
            if (session?.first?.videoId != id) return@get call.respond(HttpStatusCode.NotFound)
            val segment = try {
                playback.segment(user.id, sessionId, index, user.libraryScope())
            } catch (failure: IllegalArgumentException) {
                return@get call.respondJson(ApiError("invalid_request", failure.message ?: "Invalid segment"), HttpStatusCode.BadRequest)
            } catch (_: java.util.concurrent.TimeoutException) {
                return@get call.respond(HttpStatusCode.ServiceUnavailable)
            } ?: return@get call.respond(HttpStatusCode.NotFound)
            call.response.headers.append("Cache-Control", "private, no-store")
            call.respondOutputStream(ContentType.parse("video/mp2t"), contentLength = segment.contentLength) {
                var transferred = 0L
                try {
                    segment.stream.use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            write(buffer, 0, count)
                            transferred += count
                        }
                    }
                } finally {
                    if (transferStatistics != null) withContext(NonCancellable + Dispatchers.IO) {
                        transferStatistics.record(user.id, TransferKind.STREAM, transferred)
                    }
                }
            }
        }
        delete("/{sessionId}") {
            val user = call.principal<LocalUserPrincipal>() ?: return@delete call.respond(HttpStatusCode.Unauthorized)
            val sessionId = call.parameters["sessionId"] ?: return@delete call.respond(HttpStatusCode.NotFound)
            if (!playback.close(user.id, sessionId)) return@delete call.respond(HttpStatusCode.NotFound)
            call.respond(HttpStatusCode.NoContent)
        }
    }
}
