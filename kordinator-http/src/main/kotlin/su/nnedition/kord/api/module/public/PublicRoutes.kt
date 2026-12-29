package su.nnedition.kord.api.module.public

import su.nnedition.kord.api.module.player.requirePlayer
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.head
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.authDispatcher
import su.nnedition.kord.api.module.share.PublicShareResponse
import su.nnedition.kord.api.module.share.PublicShareTrackResponse
import su.nnedition.kord.api.scanDispatcher
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.respondPublicShareTrack
import su.nnedition.kord.api.support.toResponse

fun Route.publicRoutes(
    context: ApiContext,
) {
    get("/api/v1/health") {
        call.respondJson(HealthResponse("UP"))
    }
    get("/api/v1/public/shares/{token}") {
        val service = context.collection.shares ?: return@get call.respondUnavailable("Share storage is not configured")
        val token = call.parameters["token"] ?: return@get call.respond(HttpStatusCode.NotFound)
        val share = withContext(authDispatcher) { service.publicShare(token) }
            ?: return@get call.respond(HttpStatusCode.NotFound)
        val tracks = context.catalog.media?.let { catalog ->
            withContext(scanDispatcher) { catalog.tracksByCoreIds(share.trackIds) }
        }.orEmpty()
        if (tracks.size != share.trackIds.size) return@get call.respond(HttpStatusCode.NotFound)
        call.respondJson(PublicShareResponse(share.description, share.expiresAt?.toString(), tracks.map {
                    PublicShareTrackResponse(
                        it.toResponse(),
                        "/api/v1/public/shares/$token/tracks/${it.id}/stream"
                    )
        }))
    }
    get("/api/v1/public/shares/{token}/tracks/{trackId}/stream") {
        val playerId = call.requirePlayer(context.accounts.auth?.players, call.parameters["token"]) ?: return@get
        respondPublicShareTrack(call, context.monitoring.transfers, playerId, context.collection.shares, context.library.scans, context.catalog.media, head = false)
    }
    head("/api/v1/public/shares/{token}/tracks/{trackId}/stream") {
        val playerId = call.requirePlayer(context.accounts.auth?.players, call.parameters["token"]) ?: return@head
        respondPublicShareTrack(call, context.monitoring.transfers, playerId, context.collection.shares, context.library.scans, context.catalog.media, head = true)
    }
}
