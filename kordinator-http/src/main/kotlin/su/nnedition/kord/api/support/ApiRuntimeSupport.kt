package su.nnedition.kord.api.support

import io.ktor.server.response.respond
import su.nnedition.kord.serialization.KordinatorJson
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import kotlinx.coroutines.withContext
import su.nnedition.kord.service.MediaCatalogService
import su.nnedition.kord.domain.library.LibraryScan
import su.nnedition.kord.domain.playback.SavedPlayQueue
import su.nnedition.kord.domain.playlist.UserPlaylist
import su.nnedition.kord.api.module.admin.library.ScanResponse
import su.nnedition.kord.api.module.playlist.PlaylistResponse
import su.nnedition.kord.api.module.track.TrackSummaryResponse
import su.nnedition.kord.api.module.user.playback.PlayQueueResponse
import su.nnedition.kord.domain.catalog.CatalogTrack
import su.nnedition.kord.api.scanDispatcher

internal const val MAX_PASSWORD_LENGTH = 1_024

internal val apiJson = KordinatorJson.api

internal suspend inline fun <reified T : Any> ApplicationCall.respondJson(value: T, status: HttpStatusCode = HttpStatusCode.OK) {
    respond(status, value)
}

internal fun LibraryScan.toResponse() = ScanResponse(
    id, libraryId, state, tracksScanned, errorCount, startedAt.toString(), finishedAt?.toString(),
)

private fun CatalogTrack.toSummary() = TrackSummaryResponse(
    id, title, artist, album, durationSeconds, artists, artistIds.map(Long::toString),
    albumId?.toString(), albumArtistId?.toString(),
)

internal fun UserPlaylist.toResponse() = PlaylistResponse(
    id,
    name,
    createdAt.toString(),
    updatedAt.toString(),
    visibility,
    description,
    tracks.map { it.id },
    tracks.map { it.toSummary() },
)

internal suspend fun SavedPlayQueue.toResponse(
    mediaCatalogService: MediaCatalogService,
    accessibleLibraryIds: Set<Long>?,
): PlayQueueResponse {
    val tracksById = withContext(scanDispatcher) {
        mediaCatalogService.tracksByCoreIds(trackIds.distinct(), accessibleLibraryIds)
    }.associateBy { it.id }

    val visibleTracks = trackIds.mapNotNull { tracksById[it] }
    return PlayQueueResponse(
        trackIds = visibleTracks.map { it.id },
        currentTrackId = currentTrackId?.takeIf { it in tracksById },
        positionMillis = positionMillis,
        updatedAt = updatedAt?.toString(),
        tracks = visibleTracks.map { it.toSummary() },
    )
}
