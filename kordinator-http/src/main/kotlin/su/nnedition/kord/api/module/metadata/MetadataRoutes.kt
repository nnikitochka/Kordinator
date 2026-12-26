package su.nnedition.kord.api.module.metadata

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.error.respondInvalidRequest
import su.nnedition.kord.api.error.respondUnavailable
import su.nnedition.kord.api.scanDispatcher
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.api.support.decodeCatalogId
import su.nnedition.kord.api.support.respondJson
import su.nnedition.kord.domain.Artist

fun Route.metadataRoutes(
    context: ApiContext,
) {
    get("/tracks/{id}/metadata") {
        val catalog = context.catalog.media
        val files = context.library.files
        val metadata = context.catalog.topSongs
        if (catalog == null || files == null || metadata == null) {
            call.respondUnavailable("Track metadata lookup is not configured")
            return@get
        }
        val trackId = call.parameters["id"]?.toLongOrNull()
        if (trackId == null || trackId < 0) {
            call.respondInvalidRequest("Track ID must be a non-negative number")
            return@get
        }
        val track = withContext(scanDispatcher) { catalog.track(trackId, call.catalogLibraryScope()) }
            ?: return@get call.respond(HttpStatusCode.NotFound)
        val mediaFile = withContext(Dispatchers.IO) { files.getMediaFile(track.relativePath, track.libraryId.toInt()) }
            ?: return@get call.respond(HttpStatusCode.NotFound)
        val (artistBio, albumNotes) = withContext(Dispatchers.IO) {
            metadata.getArtistBio(mediaFile, Locale.getDefault()) to metadata.getAlbumNotes(mediaFile)
        }
        call.response.headers.append(HttpHeaders.CacheControl, "private, max-age=300")
        call.respondJson(
            TrackExternalMetadataResponse(
                trackId,
                artistBio?.let {
                    ArtistExternalMetadataResponse(
                        it.biography, it.musicBrainzId, it.lastFmUrl,
                        it.smallImageUrl, it.mediumImageUrl, it.largeImageUrl,
                    )
                },
                albumNotes?.let {
                    AlbumExternalMetadataResponse(
                        it.notes, it.musicBrainzId, it.lastFmUrl,
                        it.smallImageUrl, it.mediumImageUrl, it.largeImageUrl,
                    )
                },
            ),
        )
    }
    get("/artists/{id}/metadata") {
        val catalog = context.catalog.media
        val metadata = context.catalog.topSongs
        if (catalog == null || metadata == null) {
            call.respondUnavailable("Artist metadata lookup is not configured")
            return@get
        }
        val id = call.parameters["id"]?.decodeCatalogId() ?: return@get call.respondInvalidRequest("Artist ID is invalid")
        val artist = withContext(scanDispatcher) { catalog.artist(id, call.catalogLibraryScope()) }
            ?: return@get call.respond(HttpStatusCode.NotFound)
        val bio = withContext(Dispatchers.IO) {
            metadata.getArtistBio(Artist(id = artist.id.toInt(), name = artist.name), Locale.getDefault())
        }
        call.response.headers.append(HttpHeaders.CacheControl, "private, max-age=300")
        call.respondJson(bio?.let {
                ArtistExternalMetadataResponse(it.biography, it.musicBrainzId, it.lastFmUrl,
                    it.smallImageUrl, it.mediumImageUrl, it.largeImageUrl)
            } ?: ArtistExternalMetadataResponse(null, null, null, null, null, null))
    }
    get("/albums/{id}/metadata") {
        val catalog = context.catalog.media
        val files = context.library.files
        val metadata = context.catalog.topSongs
        if (catalog == null || files == null || metadata == null) {
            call.respondUnavailable("Album metadata lookup is not configured")
            return@get
        }
        val albumId = call.parameters["id"]?.decodeCatalogId()
        if (albumId == null) {
            call.respondInvalidRequest("Album ID is invalid")
            return@get
        }
        val tracks = withContext(scanDispatcher) {
            catalog.tracksForAlbum(albumId, call.catalogLibraryScope())
        }
        val firstTrack = tracks.firstOrNull() ?: return@get call.respond(HttpStatusCode.NotFound)
        val mediaFile = withContext(Dispatchers.IO) { files.getMediaFile(firstTrack.relativePath, firstTrack.libraryId.toInt()) }
            ?: return@get call.respond(HttpStatusCode.NotFound)
        val notes = withContext(Dispatchers.IO) { metadata.getAlbumNotes(mediaFile) }
        call.response.headers.append(HttpHeaders.CacheControl, "private, max-age=300")
        call.respondJson(notes?.let {
                AlbumExternalMetadataResponse(it.notes, it.musicBrainzId, it.lastFmUrl,
                    it.smallImageUrl, it.mediumImageUrl, it.largeImageUrl)
            } ?: AlbumExternalMetadataResponse(null, null, null, null, null, null))
    }
}
