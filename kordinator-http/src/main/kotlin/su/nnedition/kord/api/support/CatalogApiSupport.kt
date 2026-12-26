package su.nnedition.kord.api.support

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.micrometer.core.instrument.MeterRegistry
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.withContext
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.PlayStatus
import su.nnedition.kord.domain.TransferStatus
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.service.MediaCatalogService
import su.nnedition.kord.domain.catalog.CatalogAlbum
import su.nnedition.kord.domain.catalog.CatalogArtist
import su.nnedition.kord.service.library.scan.LibraryScanService
import su.nnedition.kord.service.UserPlaylistService
import su.nnedition.kord.domain.sharing.ShareRecord
import su.nnedition.kord.domain.catalog.CatalogTrack
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.module.admin.status.NowPlayingResponse
import su.nnedition.kord.api.module.admin.status.TransferSampleResponse
import su.nnedition.kord.api.module.admin.status.TransferStatisticsResponse
import su.nnedition.kord.api.module.album.AlbumSummaryResponse
import su.nnedition.kord.api.module.artist.ArtistSummaryResponse
import su.nnedition.kord.api.module.catalog.VideoResponse
import su.nnedition.kord.api.module.share.ShareResponse
import su.nnedition.kord.api.module.track.TrackResponse
import su.nnedition.kord.api.scanDispatcher

internal fun cacheMetric(meters: MeterRegistry, metric: String, cache: String, vararg tags: String): Double? {
    val found = meters.find(metric).tags("cache", cache).tags(*tags).meters()
    if (found.isEmpty()) return null
    val value = found.sumOf { meter -> meter.measure().sumOf { it.value } }
    return value.takeIf { it.isFinite() }
}
internal fun TransferStatus.toTransferResponse(type: String): TransferStatisticsResponse {
    val transferPlayer = player!!
    return TransferStatisticsResponse(
        type = type,
        username = transferPlayer.username,
        playerType = transferPlayer.type,
        playerName = transferPlayer.name,
        path = mediaFile?.relativePath?.toString() ?: externalFile?.fileName?.toString(),
        bytesTransferred = bytesTransferred,
        history = history.map { TransferSampleResponse(it.timestamp, it.bytesTransferred) },
    )
}
internal fun PlayStatus.toNowPlayingResponse(): NowPlayingResponse? {
    val mediaFile = mediaFile ?: return null
    val player = player ?: return null
    return NowPlayingResponse(
        transferId = transferId?.toString(),
        playerId = player.id,
        trackId = mediaFile.id,
        username = player.username,
        artist = mediaFile.artist,
        title = mediaFile.title,
        minutesAgo = minutesAgo,
    )
}
internal fun ShareRecord.toResponse(token: String?, tracks: List<TrackResponse>) = ShareResponse(
    id,
    trackIds,
    description,
    createdAt.toString(),
    expiresAt?.toString(),
    visitCount,
    lastVisitedAt?.toString(),
    token,
    tracks,
)
internal fun CatalogAlbum.toResponse() = AlbumSummaryResponse(
    id.toString(), libraryId, name, artist, year, genre, trackCount, durationSeconds, releaseDate?.toString(),
)

internal fun CatalogArtist.toResponse() = ArtistSummaryResponse(
    kordinatorCatalogId(libraryId, name), libraryId, name, albumCount, trackCount,
)

internal fun CatalogTrack.toResponse() = TrackResponse(
    id, libraryId, relativePath, title, artist, album, albumArtist, durationSeconds, sizeBytes, modifiedAt?.toString(),
    discNumber, trackNumber, year, genre, releaseDate?.toString(), accentColor, artists, albumId?.toString(),
)

internal fun MediaFile.toVideoResponse() = VideoResponse(
    id = requireNotNull(id),
    title = name,
    artist = artist,
    album = albumName,
    durationSeconds = duration?.toInt(),
    sizeBytes = fileSize,
    width = width,
    height = height,
    format = format,
)

internal fun String.decodeAlbumId(): Long? = toIntOrNull()?.takeIf { it >= 0 }?.toLong()

internal fun kordinatorCatalogId(libraryId: Long, name: String): String =
    "$libraryId.${Base64.getUrlEncoder().withoutPadding().encodeToString(name.toByteArray(Charsets.UTF_8))}"

internal fun String.decodeKordinatorCatalogId(): Pair<Long, String>? {
    return try {
        val separator = indexOf('.')
        if (separator < 1 || separator == lastIndex) return null
        val libraryId = substring(0, separator).toLongOrNull()?.takeIf { it >= 0 } ?: return null
        val name = Base64.getUrlDecoder().decode(substring(separator + 1)).toString(Charsets.UTF_8)
        if (name.isBlank()) null else libraryId to name
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun LocalUserPrincipal.catalogLibraryScope(): Set<Long>? =
    if (isAdmin) null else allowedLibraryIds

internal fun ApplicationCall.catalogLibraryScope(): Set<Long>? {
    val user = principal<LocalUserPrincipal>() ?: return emptySet()
    return user.catalogLibraryScope()
}

internal suspend fun respondTrackArtwork(
    call: ApplicationCall,
    catalog: MediaCatalogService?,
    scan: LibraryScanService?,
    head: Boolean,
) {
    if (catalog == null || scan == null) {
        call.respondUnavailable("Track artwork is not configured")
        return
    }
    val trackId = call.parameters["id"]?.toLongOrNull()?.takeIf { it >= 0 }
    if (trackId == null) {
        call.respondInvalidRequest("Track ID must be a non-negative number")
        return
    }
    val track = withContext(scanDispatcher) { catalog.track(trackId, call.catalogLibraryScope()) }
        ?: return call.respond(HttpStatusCode.NotFound)
    val artwork = withContext(scanDispatcher) { scan.artwork(track.libraryId, track.relativePath) }
        ?: return call.respond(HttpStatusCode.NotFound)
    call.respondArtwork(artwork.bytes, artwork.contentType, head)
}

internal suspend fun respondCatalogEntityArtwork(
    call: ApplicationCall,
    catalog: MediaCatalogService?,
    scan: LibraryScanService?,
    artist: Boolean,
    head: Boolean,
) {
    if (catalog == null || scan == null) {
        call.respondUnavailable("Catalog artwork is not configured")
        return
    }
    val id = call.parameters["id"]
    val scope = call.catalogLibraryScope()
    val tracks = if (artist) {
        val selector = id?.decodeKordinatorCatalogId() ?: return call.respondInvalidRequest("Artist ID is invalid")
        withContext(scanDispatcher) {
            catalog.tracksForArtist(selector.first, selector.second, scope).ifEmpty {
                catalog.tracksForAlbumOwner(selector.first, selector.second, scope)
            }
        }
    } else {
        val albumId = id?.decodeAlbumId() ?: return call.respondInvalidRequest("Album ID is invalid")
        withContext(scanDispatcher) { catalog.tracksForAlbum(albumId, scope) }
    }
    val track = tracks.firstOrNull()
    if (track == null) {
        call.respond(HttpStatusCode.NotFound)
        return
    }
    val artwork = withContext(scanDispatcher) { scan.artwork(track.libraryId, track.relativePath) }
    if (artwork == null) call.respond(HttpStatusCode.NotFound)
    else call.respondArtwork(artwork.bytes, artwork.contentType, head)
}

internal suspend fun respondPlaylistArtwork(
    call: ApplicationCall,
    playlists: UserPlaylistService?,
    scan: LibraryScanService?,
    head: Boolean,
) {
    val actor = call.principal<LocalUserPrincipal>()
        ?: return call.respond(HttpStatusCode.Unauthorized)
    val id = call.parameters["id"]?.toLongOrNull()?.takeIf { it >= 0 }
        ?: return call.respondInvalidRequest("Playlist ID must be a non-negative number")
    if (playlists == null) {
        call.respondUnavailable("Playlist storage is not configured")
        return
    }
    val playlist = withContext(scanDispatcher) { playlists.get(actor.id, id, actor.catalogLibraryScope()) }
        ?: return call.respond(HttpStatusCode.NotFound)
    val track = playlist.tracks.firstOrNull() ?: return call.respond(HttpStatusCode.NotFound)
    if (scan == null) {
        call.respondUnavailable("Library artwork is not configured")
        return
    }
    val artwork = withContext(scanDispatcher) { scan.artwork(track.libraryId, track.relativePath) }
        ?: return call.respond(HttpStatusCode.NotFound)
    call.respondArtwork(artwork.bytes, artwork.contentType, head)
}

internal suspend fun ApplicationCall.respondArtwork(bytes: ByteArray, contentType: String, head: Boolean) {
    response.headers.append(HttpHeaders.CacheControl, "private, max-age=300")
    val etag = "\"${MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }}\""
    setRepresentationValidators(etag, null)
    if (isNotModified(etag, null)) {
        respond(HttpStatusCode.NotModified)
        return
    }
    if (head) {
        respond(object : OutgoingContent.NoContent() {
            override val contentType = ContentType.parse(contentType)
        })
    } else {
        respondBytes(bytes, ContentType.parse(contentType))
    }
}
