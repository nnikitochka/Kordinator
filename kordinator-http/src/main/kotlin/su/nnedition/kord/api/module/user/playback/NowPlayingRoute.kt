package su.nnedition.kord.api.module.user.playback

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.authDispatcher
import su.nnedition.kord.api.module.admin.status.NowPlayingResponse
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.playback.visiblePlayback

internal fun Route.nowPlayingRoute(context: ApiContext) {
    get("/now-playing") {
        val viewer = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val response = withContext(authDispatcher) {
            val settings = context.admin.settings ?: return@withContext emptyList()
            val entries = context.accounts.auth?.players?.visiblePlayback(settings).orEmpty()
            if (entries.isEmpty()) return@withContext emptyList()
            val tracks = context.catalog.media?.tracksByCoreIds(entries.map { it.trackId }.distinct(), viewer.catalogLibraryScope())
                .orEmpty().associateBy { it.id }
            entries.mapNotNull { entry ->
                val track = tracks[entry.trackId] ?: return@mapNotNull null
                NowPlayingResponse(null, entry.player.id, track.id, entry.player.username, track.artist, track.title, entry.minutesAgo)
            }
        }
        call.respondJson(response)
    }
}
