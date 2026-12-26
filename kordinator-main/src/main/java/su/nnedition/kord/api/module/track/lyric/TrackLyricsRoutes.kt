package su.nnedition.kord.api.module.track.lyric

import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.error.ApiError
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.scanDispatcher

fun Route.trackLyricsRoutes(context: ApiContext) {
    get("/tracks/{id}/lyrics") {
        val service = context.catalog.lyrics
        if (service == null) {
            call.respondJson(ApiError("unavailable", "Track lyrics are not configured"), HttpStatusCode.ServiceUnavailable)
            return@get
        }
        val trackId = call.parameters["id"]?.toLongOrNull()
        if (trackId == null || trackId !in 0..Int.MAX_VALUE.toLong()) {
            call.respondJson(ApiError("invalid_request", "Track ID must be a non-negative integer"), HttpStatusCode.BadRequest)
            return@get
        }
        val lyrics = withContext(scanDispatcher) { service.get(trackId, call.catalogLibraryScope()) }
            ?: return@get call.respondJson(ApiError("not_found", "Lyrics not found"), HttpStatusCode.NotFound)
        call.respondJson(TrackLyricsResponse(lyrics.offsetMillis, lyrics.lines.map { TrackLyricLineResponse(it.startMs, it.text) }))
    }
}
