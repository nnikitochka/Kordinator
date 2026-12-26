package su.nnedition.kord.api

import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.bearer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.module.admin.audit.adminEventJournalRoutes
import su.nnedition.kord.api.module.admin.database.databaseRoutes
import su.nnedition.kord.api.module.admin.library.adminLibraryRoutes
import su.nnedition.kord.api.module.admin.library.libraryScanRoutes
import su.nnedition.kord.api.module.admin.player.adminPlayerRoutes
import su.nnedition.kord.api.module.admin.settings.adminSettingsRoutes
import su.nnedition.kord.api.module.admin.status.adminStatusRoutes
import su.nnedition.kord.api.module.admin.user.adminUserLibrariesRoutes
import su.nnedition.kord.api.module.admin.user.adminUserManagementRoutes
import su.nnedition.kord.api.module.admin.user.adminUserRoutes
import su.nnedition.kord.api.module.album.albumRoutes
import su.nnedition.kord.api.module.artist.artistRoutes
import su.nnedition.kord.api.module.artwork.artworkRoutes
import su.nnedition.kord.api.module.auth.authRoutes
import su.nnedition.kord.api.module.catalog.catalogRoutes
import su.nnedition.kord.api.module.favorite.favoriteRoutes
import su.nnedition.kord.api.module.media.mediaRoutes
import su.nnedition.kord.api.module.metadata.metadataRoutes
import su.nnedition.kord.api.module.playlist.playlistRoutes
import su.nnedition.kord.api.module.public.publicRoutes
import su.nnedition.kord.api.module.search.searchRoutes
import su.nnedition.kord.api.module.share.shareRoutes
import su.nnedition.kord.api.module.track.lyric.trackLyricsRoutes
import su.nnedition.kord.api.module.track.trackRoutes
import su.nnedition.kord.api.module.user.playback.userPlaybackRoutes
import su.nnedition.kord.api.module.user.profile.userProfileRoutes
import su.nnedition.kord.serialization.KordinatorJson

internal val authDispatcher = Dispatchers.IO.limitedParallelism(4)
internal val scanDispatcher = Dispatchers.IO.limitedParallelism(2)
internal const val MAX_AVATAR_BYTES = 5 * 1024 * 1024
internal const val MAX_DATABASE_IMPORT_BYTES = 256L * 1024 * 1024
internal const val MAX_DATABASE_IMPORT_EXPANDED_BYTES = 1024L * 1024 * 1024

/** Installs Ktor plugins and registers the HTTP routes for the configured services. */
fun Application.configureApiRouting(api: ApiContext = ApiContext()) {
    val scanScope = api.library.scans?.let { CoroutineScope(SupervisorJob() + scanDispatcher) }
    if (scanScope != null) monitor.subscribe(ApplicationStopped) { scanScope.cancel() }
    api.accounts.passwordRecovery?.let { recovery ->
        monitor.subscribe(ApplicationStopped) { recovery.close() }
    }
    if (api.accounts.auth != null && api.library.files != null) {
        api.playback.video?.let { video -> monitor.subscribe(ApplicationStopped) { video.close() } }
    }

    install(ContentNegotiation) {
        json(KordinatorJson.api)
    }
    install(Authentication) {
        bearer("server-session") {
            authenticate { credentials ->
                api.accounts.auth?.let { withContext(authDispatcher) { it.authenticate(credentials.token) } }
            }
        }
    }
    routing {
        publicRoutes(api)
        if (api.accounts.auth != null) {
            route("/api/v1") {
                authenticate("server-session") {
                    artworkRoutes(api)
                    searchRoutes(api)
                    albumRoutes(api)
                    artistRoutes(api)
                    catalogRoutes(api)
                    trackRoutes(api)
                    trackLyricsRoutes(api)
                    metadataRoutes(api)
                    mediaRoutes(api)
                }
                authRoutes(api)
                authenticate("server-session") {
                    shareRoutes(api)
                    playlistRoutes(api)
                    userProfileRoutes(api)
                    userPlaybackRoutes(api)
                    favoriteRoutes(api)
                    adminStatusRoutes(api)
                    adminEventJournalRoutes(api)
                    adminSettingsRoutes(api, scanScope)
                    adminPlayerRoutes(api)
                    databaseRoutes(api)
                    adminUserRoutes(api)
                    adminUserManagementRoutes(api)
                    adminUserLibrariesRoutes(api)
                    adminLibraryRoutes(api, scanScope)
                    libraryScanRoutes(api, scanScope)
                }
            }
        }
    }
}
