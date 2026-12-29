package su.nnedition.kord.api.module.video.playback

import su.nnedition.kord.api.module.player.requirePlayer
import su.nnedition.kord.service.playback.PlayerRegistry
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
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.VideoPlaybackSessionService
import su.nnedition.kord.service.UserTransferStatisticsService
import su.nnedition.kord.domain.user.TransferKind
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.support.receiveJsonRequest
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.toResponse

fun Route.videoPlaybackRoutes(
    players: PlayerRegistry?,
    mediaFiles: MediaFileService,
    playback: VideoPlaybackSessionService,
    transferStatistics: UserTransferStatisticsService? = null,
) {
    fun su.nnedition.kord.domain.MediaFile?.isAccessibleVideo(user: LocalUserPrincipal): Boolean {
        if (this == null || !isVideo || !isPresent) return false
        val allowed = user.catalogLibraryScope()
        return allowed == null || folderId!!.toLong() in allowed
    }

    route("/videos/{videoId}/playback-sessions") {
        post {
            val playerId = call.requirePlayer(players) ?: return@post
            val user = call.principal<LocalUserPrincipal>() ?: return@post call.respond(HttpStatusCode.Unauthorized)
            val id = call.parameters["videoId"]?.toIntOrNull()?.takeIf { it >= 0 }
                ?: return@post call.respondInvalidRequest("Video ID must be a non-negative integer")
            val file = withContext(Dispatchers.IO) { mediaFiles.getMediaFile(id) }
            if (!file.isAccessibleVideo(user)) return@post call.respond(HttpStatusCode.NotFound)
            val request = call.receiveJsonRequest<CreateVideoPlaybackRequest>("Expected video playback settings as JSON") ?: return@post
            try {
                val session = playback.create(user.id, playerId, file!!, request.bitrateKbps, request.width, request.height, request.audioTrack)
                call.respondJson(session.toResponse(), HttpStatusCode.Created)
            } catch (failure: IllegalArgumentException) {
                call.respondInvalidRequest(failure.message ?: "Invalid playback settings")
            }
        }
        get("/{sessionId}/playlist.m3u8") {
            val playerId = call.requirePlayer(players) ?: return@get
            val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
            val id = call.parameters["videoId"]?.toIntOrNull() ?: return@get call.respond(HttpStatusCode.NotFound)
            val sessionId = call.parameters["sessionId"] ?: return@get call.respond(HttpStatusCode.NotFound)
            val video = withContext(Dispatchers.IO) { mediaFiles.getMediaFile(id) }
            if (!video.isAccessibleVideo(user)) return@get call.respond(HttpStatusCode.NotFound)
            val playlist = playback.playlist(user.id, playerId, sessionId, user.catalogLibraryScope()) ?: return@get call.respond(HttpStatusCode.NotFound)
            if (playlist.first.videoId != id) return@get call.respond(HttpStatusCode.NotFound)
            call.response.headers.append("Cache-Control", "no-store")
            call.respondText(playlist.second, ContentType.parse("application/vnd.apple.mpegurl"))
        }
        get("/{sessionId}/segments/{index}.ts") {
            val playerId = call.requirePlayer(players) ?: return@get
            val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
            val id = call.parameters["videoId"]?.toIntOrNull() ?: return@get call.respond(HttpStatusCode.NotFound)
            val sessionId = call.parameters["sessionId"] ?: return@get call.respond(HttpStatusCode.NotFound)
            val index = call.parameters["index"]?.toIntOrNull()
                ?: return@get call.respondInvalidRequest("Segment index must be a non-negative integer")
            val video = withContext(Dispatchers.IO) { mediaFiles.getMediaFile(id) }
            if (!video.isAccessibleVideo(user)) return@get call.respond(HttpStatusCode.NotFound)
            val session = playback.playlist(user.id, playerId, sessionId, user.catalogLibraryScope())
            if (session?.first?.videoId != id) return@get call.respond(HttpStatusCode.NotFound)
            val segment = try {
                playback.segment(user.id, playerId, sessionId, index, user.catalogLibraryScope())
            } catch (failure: IllegalArgumentException) {
                return@get call.respondInvalidRequest(failure.message ?: "Invalid segment")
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
            val playerId = call.requirePlayer(players) ?: return@delete
            val user = call.principal<LocalUserPrincipal>() ?: return@delete call.respond(HttpStatusCode.Unauthorized)
            val sessionId = call.parameters["sessionId"] ?: return@delete call.respond(HttpStatusCode.NotFound)
            if (!playback.close(user.id, playerId, sessionId)) return@delete call.respond(HttpStatusCode.NotFound)
            call.respond(HttpStatusCode.NoContent)
        }
    }
}
