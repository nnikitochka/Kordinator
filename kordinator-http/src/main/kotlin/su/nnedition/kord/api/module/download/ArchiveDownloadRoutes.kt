package su.nnedition.kord.api.module.download

import su.nnedition.kord.api.module.player.requirePlayer
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.coroutines.withContext
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.scanDispatcher
import su.nnedition.kord.api.support.catalogLibraryScope
import su.nnedition.kord.api.support.decodeCatalogId
import su.nnedition.kord.security.LocalUserPrincipal
import su.nnedition.kord.domain.catalog.CatalogTrack
import java.nio.file.Files
import java.nio.file.LinkOption

private const val MAX_ARCHIVE_FILES = 5000

private fun selectFiles(files: List<ArchiveFile>, rawIndices: List<String>?): List<ArchiveFile>? {
    if (rawIndices == null) return files
    if (rawIndices.size > MAX_ARCHIVE_FILES) return null
    return rawIndices.map { raw ->
        val index = raw.toIntOrNull() ?: return null
        files.getOrNull(index) ?: return null
    }
}

fun Route.archiveDownloadRoutes(context: ApiContext) {
    suspend fun filesForTracks(tracks: List<CatalogTrack>): List<ArchiveFile>? {
        val scan = context.library.scans ?: return null
        val folders = context.library.folders ?: return null
        if (tracks.size > MAX_ARCHIVE_FILES) return null
        return withContext(scanDispatcher) {
            tracks.mapIndexed { index, track ->
                if (track.libraryId !in 0..Int.MAX_VALUE.toLong() || folders.getMusicFolderById(track.libraryId.toInt()) == null) return@withContext null
                val file = scan.streamFile(track.libraryId, track.relativePath) ?: return@withContext null
                val name = file.path.fileName.toString().replace(Regex("[\\\\/:\\p{Cntrl}]"), "_")
                ArchiveFile(file.path, "${(index + 1).toString().padStart(4, '0')}_$name")
            }
        }
    }

    get("/videos/{id}/download") {
        val playerId = call.requirePlayer(context.accounts.auth?.players) ?: return@get
        val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val mediaFiles = context.library.files ?: return@get call.respond(HttpStatusCode.ServiceUnavailable)
        val mediaFolders = context.library.folders ?: return@get call.respond(HttpStatusCode.ServiceUnavailable)
        val scan = context.library.scans ?: return@get call.respond(HttpStatusCode.ServiceUnavailable)
        val id = call.parameters["id"]?.toIntOrNull()?.takeIf { it >= 0 } ?: return@get call.respond(HttpStatusCode.BadRequest)
        val file = withContext(scanDispatcher) {
            val video = mediaFiles.getMediaFile(id) ?: return@withContext null
            val folderId = video.folderId ?: return@withContext null
            val scope = user.catalogLibraryScope()
            if (!video.isVideo || !video.isPresent || scope != null && folderId.toLong() !in scope ||
                mediaFolders.getMusicFolderById(folderId) == null) return@withContext null
            scan.streamFile(folderId.toLong(), video.path ?: return@withContext null)
        } ?: return@get call.respond(HttpStatusCode.NotFound)
        call.respondDownloadFile(file, user.id, playerId, context.accounts.auth?.transferStatistics, context.monitoring.transfers, context.admin.settings?.getDownloadBitrateLimiter())
    }

    get("/albums/{id}/download") {
        val playerId = call.requirePlayer(context.accounts.auth?.players) ?: return@get
        val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val catalog = context.catalog.media ?: return@get call.respond(HttpStatusCode.ServiceUnavailable)
        if (context.library.scans == null) return@get call.respond(HttpStatusCode.ServiceUnavailable)
        val albumId = call.parameters["id"]?.decodeCatalogId() ?: return@get call.respond(HttpStatusCode.BadRequest)
        val tracks = withContext(scanDispatcher) { catalog.tracksForAlbum(albumId, user.catalogLibraryScope()) }
        if (tracks.isEmpty()) return@get call.respond(HttpStatusCode.NotFound)
        val files = filesForTracks(tracks) ?: return@get call.respond(HttpStatusCode.NotFound)
        val indices = call.request.queryParameters.getAll("index")
        val selected = selectFiles(files, indices) ?: return@get call.respond(HttpStatusCode.BadRequest)
        val artwork = if (indices == null) withContext(scanDispatcher) {
            context.library.scans.artwork(tracks.first().libraryId, tracks.first().relativePath)
        } else null
        val extension = when (artwork?.contentType) {
            "image/png" -> "png"
            "image/gif" -> "gif"
            "image/bmp" -> "bmp"
            else -> "jpg"
        }
        val entries = if (artwork == null) selected else selected + ArchiveFile(null, "cover.$extension", artwork.bytes)
        call.respondArchive(requireNotNull(tracks.first().album), entries, user.id, playerId, context.accounts.auth?.transferStatistics, context.monitoring.transfers, context.admin.settings?.getDownloadBitrateLimiter())
    }

    get("/playlists/{id}/download") {
        val playerId = call.requirePlayer(context.accounts.auth?.players) ?: return@get
        val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val playlists = context.collection.playlists ?: return@get call.respond(HttpStatusCode.ServiceUnavailable)
        if (context.library.scans == null) return@get call.respond(HttpStatusCode.ServiceUnavailable)
        val id = call.parameters["id"]?.toLongOrNull()?.takeIf { it >= 0 } ?: return@get call.respond(HttpStatusCode.BadRequest)
        val playlist = withContext(scanDispatcher) { playlists.get(user.id, id, user.catalogLibraryScope()) }
            ?: return@get call.respond(HttpStatusCode.NotFound)
        val rawIds = withContext(scanDispatcher) { playlists.runtimeTrackIds(id) }
        if (rawIds.size != playlist.tracks.size) return@get call.respond(HttpStatusCode.NotFound)
        val files = filesForTracks(playlist.tracks) ?: return@get call.respond(HttpStatusCode.NotFound)
        val selected = selectFiles(files, call.request.queryParameters.getAll("index")) ?: return@get call.respond(HttpStatusCode.BadRequest)
        call.respondArchive(playlist.name, selected, user.id, playerId, context.accounts.auth?.transferStatistics, context.monitoring.transfers, context.admin.settings?.getDownloadBitrateLimiter())
    }

    get("/me/play-queue/download") {
        val playerId = call.requirePlayer(context.accounts.auth?.players) ?: return@get
        val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val queue = context.playback.queue ?: return@get call.respond(HttpStatusCode.ServiceUnavailable)
        val catalog = context.catalog.media ?: return@get call.respond(HttpStatusCode.ServiceUnavailable)
        if (context.library.scans == null) return@get call.respond(HttpStatusCode.ServiceUnavailable)
        val ids = withContext(scanDispatcher) { queue.get(user.id).trackIds }
        val tracks = withContext(scanDispatcher) { catalog.tracksByCoreIds(ids, user.catalogLibraryScope()) }
        if (tracks.size != ids.size) return@get call.respond(HttpStatusCode.NotFound)
        val files = filesForTracks(tracks) ?: return@get call.respond(HttpStatusCode.NotFound)
        val selected = selectFiles(files, call.request.queryParameters.getAll("index")) ?: return@get call.respond(HttpStatusCode.BadRequest)
        call.respondArchive("play-queue", selected, user.id, playerId, context.accounts.auth?.transferStatistics, context.monitoring.transfers, context.admin.settings?.getDownloadBitrateLimiter())
    }

    get("/library/directories/{id}/download") {
        val playerId = call.requirePlayer(context.accounts.auth?.players) ?: return@get
        val user = call.principal<LocalUserPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val mediaFiles = context.library.files ?: return@get call.respond(HttpStatusCode.ServiceUnavailable)
        val mediaFolders = context.library.folders ?: return@get call.respond(HttpStatusCode.ServiceUnavailable)
        val id = call.parameters["id"]?.toIntOrNull()?.takeIf { it > 0 } ?: return@get call.respond(HttpStatusCode.BadRequest)
        val selected = try {
            withContext(scanDispatcher) {
                val directory = mediaFiles.getMediaFile(id) ?: return@withContext null
                val folderId = directory.folderId ?: return@withContext null
                val scope = user.catalogLibraryScope()
                if (!directory.isDirectory || !directory.isPresent || scope != null && folderId.toLong() !in scope) return@withContext null
                val folder = mediaFolders.getMusicFolderById(folderId) ?: return@withContext null
                val root = folder.path.toRealPath()
                val candidate = root.resolve(directory.path).normalize()
                if (!candidate.startsWith(root) || Files.isSymbolicLink(candidate)) return@withContext null
                val directoryPath = candidate.toRealPath()
                if (!directoryPath.startsWith(root) || !Files.isDirectory(directoryPath)) return@withContext null
                val files = Files.walk(directoryPath).use { paths ->
                    paths.filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
                        .filter { path -> directoryPath.relativize(path).none { it.toString().startsWith('.') } }
                        .limit((MAX_ARCHIVE_FILES + 1).toLong())
                        .map { path -> ArchiveFile(path, directoryPath.relativize(path).joinToString("/") { part ->
                            part.toString().map { char -> if (char == '\\' || char == ':' || char.isISOControl()) '_' else char }.joinToString("")
                        }) }
                        .toList().sortedBy { it.name }
                }
                directory.name to files
            }
        } catch (_: java.io.IOException) {
            null
        } ?: return@get call.respond(HttpStatusCode.NotFound)
        if (selected.second.size > MAX_ARCHIVE_FILES) return@get call.respond(HttpStatusCode.PayloadTooLarge)
        val files = selectFiles(selected.second, call.request.queryParameters.getAll("index")) ?: return@get call.respond(HttpStatusCode.BadRequest)
        call.respondArchive(selected.first, files, user.id, playerId, context.accounts.auth?.transferStatistics, context.monitoring.transfers, context.admin.settings?.getDownloadBitrateLimiter())
    }
}
