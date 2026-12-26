package su.nnedition.kord.api.module.catalog

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.coroutines.withContext
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.error.ApiError
import su.nnedition.kord.api.authDispatcher
import su.nnedition.kord.api.error.respondForbidden
import su.nnedition.kord.api.module.library.libraryRoutes
import su.nnedition.kord.api.module.track.tag.trackTagRoutes
import su.nnedition.kord.api.module.video.bookmark.videoBookmarkRoutes
import su.nnedition.kord.api.module.video.caption.videoCaptionRoutes
import su.nnedition.kord.api.module.video.playback.videoPlaybackRoutes
import su.nnedition.kord.api.scanDispatcher
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.api.support.apiJson
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.api.support.toVideoResponse
import su.nnedition.kord.domain.metadata.MetadataIssueType

fun Route.catalogRoutes(
    context: ApiContext,
) {
    if (context.library.files != null && context.library.folders != null) {
        libraryRoutes(context.library.files, context.library.folders,
            currentUser = { applicationCall: ApplicationCall -> applicationCall.principal<LocalUserPrincipal>() },
            json = apiJson,
            apiPrefix = "",
        )
    }
    if (context.library.tags != null && context.library.files != null && context.library.folders != null) {
        trackTagRoutes(context.library.tags, context.library.files, context.library.folders, context)
    }
    get("/admin/metadata-issues") {
        val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        if (user.role != "ADMIN") {
            call.respondForbidden("Administrator role required")
            return@get
        }
        val metadataIssueService = context.library.metadataIssues
        if (metadataIssueService == null) {
            call.respondJson(ApiError("unavailable", "Metadata issue scanner is not configured"), HttpStatusCode.ServiceUnavailable)
            return@get
        }
        val rawLimit = call.request.queryParameters["limit"]
        val limit = rawLimit?.toIntOrNull() ?: if (rawLimit == null) 50 else null
        val rawOffset = call.request.queryParameters["offset"]
        val offset = rawOffset?.toIntOrNull() ?: if (rawOffset == null) 0 else null
        val rawLibraryId = call.request.queryParameters["libraryId"]
        val libraryId = rawLibraryId?.toIntOrNull() ?: if (rawLibraryId == null) null else -1
        val rawType = call.request.queryParameters["type"]
        val type = rawType?.let { raw -> MetadataIssueType.entries.firstOrNull { it.name == raw } }
        if (limit == null || limit !in 1..100 || offset == null || offset < 0 || libraryId == -1 || (rawType != null && type == null)) {
            call.respondJson(ApiError("invalid_request", "Invalid libraryId, type, limit, or offset"), HttpStatusCode.BadRequest)
            return@get
        }
        val page = withContext(scanDispatcher) { metadataIssueService.findIssues(libraryId, type, limit, offset) }
        call.respondJson(page)
    }
    if (context.playback.video != null && context.library.files != null) {
        videoPlaybackRoutes(context.library.files, context.playback.video, context.accounts.auth?.transferStatistics)
    }
    videoBookmarkRoutes(context.playback.videoBookmarks, apiJson, scanDispatcher)
    get("/libraries") {
        val user = call.principal<LocalUserPrincipal>()
            ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val folders = context.library.folders
            ?: return@get call.respondJson(ApiError("unavailable", "Library service is not configured"), HttpStatusCode.ServiceUnavailable)
        val scope = user.catalogLibraryScope()
        val libraries = withContext(authDispatcher) {
            folders.accessibleFolders(scope)
                .sortedWith(compareBy<MusicFolder> { it.name }.thenBy { it.id })
                .map { folder -> AvailableLibraryResponse(requireNotNull(folder.id).toLong(), folder.name) }
        }
        call.respondJson(libraries)
    }
    get("/genres") {
        val catalog = context.catalog.media
        if (catalog == null) {
            call.respondJson(ApiError("unavailable", "Track catalog is not configured"), HttpStatusCode.ServiceUnavailable)
            return@get
        }
        val user = call.principal<LocalUserPrincipal>()
            ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val genres = withContext(scanDispatcher) { catalog.genres(user.catalogLibraryScope(), context.catalog.genreSeparators) }
        call.respondJson(GenreListResponse(genres.map {
                    GenreResponse(it.name, it.trackCount, it.albumCount)
                }, genres.size))
    }
    get("/videos") {
        val user = call.principal<LocalUserPrincipal>()
            ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val catalog = context.library.catalog
        if (catalog == null) {
            call.respondJson(ApiError("unavailable", "Video catalog is not configured"), HttpStatusCode.ServiceUnavailable)
            return@get
        }
        val rawLimit = call.request.queryParameters["limit"]
        val limit = rawLimit?.toIntOrNull() ?: if (rawLimit == null) 50 else null
        val rawOffset = call.request.queryParameters["offset"]
        val offset = rawOffset?.toIntOrNull() ?: if (rawOffset == null) 0 else null
        if (limit == null || limit !in 1..100 || offset == null || offset < 0) {
            call.respondJson(
                ApiError("invalid_request", "Limit must be between 1 and 100 and offset must be non-negative"),
                HttpStatusCode.BadRequest,
            )
            return@get
        }
        val scope = user.catalogLibraryScope()
        val page = withContext(scanDispatcher) { catalog.videos(scope, limit, offset) }
        call.respondJson(VideoPage(page.items.map { it.toVideoResponse() }, limit, offset, page.hasMore))
    }
    if (context.playback.captions != null && context.library.files != null && context.library.folders != null) {
        videoCaptionRoutes(context.playback.captions, context.library.files, context.library.folders)
    }
}
