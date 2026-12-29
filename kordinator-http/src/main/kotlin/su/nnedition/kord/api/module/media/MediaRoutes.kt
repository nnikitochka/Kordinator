package su.nnedition.kord.api.module.media

import su.nnedition.kord.api.module.player.requirePlayer
import io.ktor.server.http.HttpRequestLifecycle
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.head
import io.ktor.server.routing.route
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.module.download.archiveDownloadRoutes
import su.nnedition.kord.api.support.respondCatalogEntityArtwork
import su.nnedition.kord.api.support.respondPlaylistArtwork
import su.nnedition.kord.api.support.respondTrackArtwork
import su.nnedition.kord.api.support.respondTrackFile

fun Route.mediaRoutes(
    context: ApiContext,
) {
    archiveDownloadRoutes(context)
    route("/tracks/{id}/stream") {
        install(HttpRequestLifecycle) { cancelCallOnClose = true }
        get {
            val playerId = call.requirePlayer(context.accounts.auth?.players) ?: return@get
            respondTrackFile(call, context.monitoring.transfers, playerId, context.library.scans, context.catalog.media, false, false,
                audioTranscoding = context.playback.audioTranscoding, mediaFiles = context.library.files, transferStatistics = context.accounts.auth?.transferStatistics)
        }
        head {
            val playerId = call.requirePlayer(context.accounts.auth?.players) ?: return@head
            respondTrackFile(call, context.monitoring.transfers, playerId, context.library.scans, context.catalog.media, false, true,
                audioTranscoding = context.playback.audioTranscoding, mediaFiles = context.library.files, transferStatistics = context.accounts.auth?.transferStatistics)
        }
    }
    get("/tracks/{id}/download") {
        val playerId = call.requirePlayer(context.accounts.auth?.players) ?: return@get
        respondTrackFile(call, context.monitoring.transfers, playerId, context.library.scans, context.catalog.media, true, false, transferStatistics = context.accounts.auth?.transferStatistics)
    }
    head("/tracks/{id}/download") {
        val playerId = call.requirePlayer(context.accounts.auth?.players) ?: return@head
        respondTrackFile(call, context.monitoring.transfers, playerId, context.library.scans, context.catalog.media, true, true, transferStatistics = context.accounts.auth?.transferStatistics)
    }
    get("/tracks/{id}/artwork") { respondTrackArtwork(call, context.catalog.media, context.library.scans, head = false) }
    head("/tracks/{id}/artwork") { respondTrackArtwork(call, context.catalog.media, context.library.scans, head = true) }
    get("/albums/{id}/artwork") {
        respondCatalogEntityArtwork(call, context.catalog.media, context.library.scans, artist = false, head = false)
    }
    head("/albums/{id}/artwork") {
        respondCatalogEntityArtwork(call, context.catalog.media, context.library.scans, artist = false, head = true)
    }
    get("/artists/{id}/artwork") {
        respondCatalogEntityArtwork(call, context.catalog.media, context.library.scans, artist = true, head = false)
    }
    head("/artists/{id}/artwork") {
        respondCatalogEntityArtwork(call, context.catalog.media, context.library.scans, artist = true, head = true)
    }
    get("/playlists/{id}/artwork") { respondPlaylistArtwork(call, context.collection.playlists, context.library.scans, head = false) }
    head("/playlists/{id}/artwork") { respondPlaylistArtwork(call, context.collection.playlists, context.library.scans, head = true) }
}
