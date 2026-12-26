package su.nnedition.kord.api.module.track.lyric

import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.error.respondError
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.scanDispatcher

fun Route.trackLyricsRoutes(context: ApiContext) {
    get("/tracks/{id}/lyrics") {
        val service = context.catalog.lyrics
        if (service == null) {
            call.respondUnavailable("Track lyrics are not configured")
            return@get
        }
        val trackId = call.parameters["id"]?.toLongOrNull()
        if (trackId == null || trackId !in 0..Int.MAX_VALUE.toLong()) {
            call.respondInvalidRequest("Track ID must be a non-negative integer")
            return@get
        }
        val lyrics = withContext(scanDispatcher) { service.get(trackId, call.catalogLibraryScope()) }
            ?: return@get call.respondError("not_found", "Lyrics not found", HttpStatusCode.NotFound)
        call.respondJson(TrackLyricsResponse(lyrics.offsetMillis, lyrics.lines.map { TrackLyricLineResponse(it.startMs, it.text) }))
    }
}
