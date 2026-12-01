package su.nnedition.kord.service.library.scan

import su.nnedition.kord.model.ReleaseDate

import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.media.MediaScannerService
import su.nnedition.kord.service.metadata.JaudiotaggerParser
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.LinkOption
import java.sql.ResultSet
import javax.imageio.ImageIO
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import javax.sql.DataSource

data class StandaloneTrack(
    val id: Long,
    val libraryId: Long,
    val relativePath: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val discNumber: Int?,
    val trackNumber: Int?,
    val year: Int?,
    val genre: String?,
    val durationSeconds: Int,
    val sizeBytes: Long,
    val modifiedAt: Instant?,
    val releaseDate: ReleaseDate? = ReleaseDate.fromYear(year),
    val accentColor: String? = null,
)

data class StandaloneTrackFile(val path: Path, val sizeBytes: Long, val contentType: String)
data class StandaloneUploadedFile(val relativePath: String, val sizeBytes: Long)
data class StandaloneArtwork(val bytes: ByteArray, val contentType: String)
data class StandaloneAlbum(
    val libraryId: Long,
    val name: String,
    val artist: String?,
    val year: Int?,
    val genre: String?,
    val trackCount: Long,
    val durationSeconds: Long,
    val releaseDate: ReleaseDate? = ReleaseDate.fromYear(year),
)
data class StandaloneArtist(val libraryId: Long, val name: String, val albumCount: Long, val trackCount: Long)

/** Coordinates the core media scan and projects its catalog entries into the Ktor API store. */
class StandaloneLibraryScanService(
    private val dataSource: DataSource,
    private val mediaFolderService: MediaFolderService,
    private val mediaFileService: MediaFileService,
    private val mediaScannerService: MediaScannerService,
) {
    init {
        recoverInterruptedScans()
    }

    @Synchronized
    fun enqueue(libraryId: Long): LibraryScan {
        val musicFolder = libraryId.takeIf { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }?.toInt()?.let {
            mediaFolderService.getMusicFolderById(it, true, true)
        }
        require(musicFolder != null && musicFolder.id?.toLong() == libraryId) { "Library does not exist" }

        val id = UUID.randomUUID().toString()
        val now = Instant.now()
        dataSource.connection.use { connection ->
            connection.prepareStatement(
                "SELECT 1 FROM library_scan_job WHERE library_id = ? AND state IN ('QUEUED', 'RUNNING')",
            ).use { statement ->
                statement.setLong(1, libraryId)
                statement.executeQuery().use {
                    if (it.next()) throw IllegalArgumentException("Library scan is already running")
                }
            }
            connection.prepareStatement(
                "INSERT INTO library_scan_job (id, library_id, state, tracks_scanned, error_count, started_at) " +
                    "VALUES (?, ?, 'QUEUED', 0, 0, ?)",
            ).use { statement ->
                statement.setString(1, id)
                statement.setLong(2, libraryId)
                statement.setTimestamp(3, Timestamp.from(now))
                statement.executeUpdate()
            }
        }
        return LibraryScan(id, libraryId, "QUEUED", 0, 0, now, null)
    }

    private fun recoverInterruptedScans() {
        dataSource.connection.use { connection ->
            connection.prepareStatement(
                "UPDATE library_scan_job SET state = 'FAILED', error_count = error_count + 1, finished_at = ? " +
                    "WHERE state IN ('QUEUED', 'RUNNING')",
            ).use { statement ->
                statement.setTimestamp(1, Timestamp.from(Instant.now()))
                statement.executeUpdate()
            }
        }
    }

    fun run(scanId: String) {
        val scan = findScan(scanId) ?: return
        val root = findLibraryRoot(scan.libraryId) ?: run {
            finish(scanId, "FAILED", scan.tracksScanned, scan.errorCount + 1)
            return
        }
        updateState(scanId, "RUNNING")
        var count = 0L
        var errors = 0L

        try {
            runCoreScan()
            val musicFolder = requireNotNull(mediaFolderService.getMusicFolderById(scan.libraryId.toInt(), true, true))
            val rootPath = root.toRealPath()
            val rootFile = mediaFileService.getMediaFile(Paths.get(""), musicFolder, true)
                ?: throw IllegalStateException("Music folder root is unavailable after scanning")
            val pending = ArrayDeque<MediaFile>()
            pending.add(rootFile)
            while (pending.isNotEmpty()) {
                val parent = pending.removeLast()
                mediaFileService.getChildrenOf(parent, true, true, true, true).forEach { mediaFile ->
                    if (mediaFile.isDirectory) {
                        pending.add(mediaFile)
                    } else if (mediaFile.isAudio) {
                        val relativePath = Paths.get(mediaFile.path).normalize()
                        val file = rootPath.resolve(relativePath).normalize()
                        if (!file.startsWith(rootPath) || Files.isSymbolicLink(file) || !Files.isRegularFile(file)) {
                            errors++
                        } else {
                            count++
                        }
                        updateProgress(scanId, count, errors)
                    }
                }
            }
            finish(scanId, "COMPLETED", count, errors)
        } catch (failure: Throwable) {
            LOG.error("Standalone music scan {} failed", scanId, failure)
            finish(scanId, "FAILED", count, errors + 1)
        }
    }

    private fun runCoreScan() {
        if (!mediaScannerService.isScanning) {
            mediaScannerService.scanLibrary()
        }
        val deadline = System.nanoTime() + CORE_SCAN_TIMEOUT_NANOS
        while (mediaScannerService.isScanning) {
            check(System.nanoTime() < deadline) { "Media library scan did not finish before timeout" }
            Thread.sleep(CORE_SCAN_POLL_MILLIS)
        }
    }

    fun latestScan(libraryId: Long): LibraryScan? = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT id, library_id, state, tracks_scanned, error_count, started_at, finished_at " +
                "FROM library_scan_job WHERE library_id = ? ORDER BY started_at DESC",
        ).use { statement ->
            statement.setLong(1, libraryId)
            statement.executeQuery().use { rows -> if (rows.next()) rows.toScan() else null }
        }
    }

    fun streamFile(libraryId: Long, relativePath: String): StandaloneTrackFile? {
        return try {
            if (libraryId !in 0..Int.MAX_VALUE.toLong()) return null
            val folderId = libraryId.toInt()
            val musicFolder = mediaFolderService.getMusicFolderById(folderId, true, true) ?: return null
            val root = musicFolder.path.toRealPath()
            val candidate = root.resolve(relativePath).normalize()
            if (!candidate.startsWith(root) || Files.isSymbolicLink(candidate)) return null
            val file = candidate.toRealPath()
            if (!file.startsWith(root) || !Files.isRegularFile(file)) return null
            val contentType = Files.probeContentType(file) ?: MIME_TYPES[file.fileName.toString().substringAfterLast('.', "").lowercase()]
                ?: "application/octet-stream"
            StandaloneTrackFile(file, Files.size(file), contentType)
        } catch (_: Exception) {
            null
        }
    }

    fun uploadFile(libraryId: Long, relativePath: String, input: InputStream): StandaloneUploadedFile {
        require(libraryId in 0..Int.MAX_VALUE.toLong()) { "Library ID is invalid" }
        val rawPath = Paths.get(relativePath.replace('\\', '/'))
        require(!rawPath.isAbsolute && !Regex("^[A-Za-z]:").containsMatchIn(relativePath) && rawPath.nameCount > 0 &&
            rawPath.none { it.toString() == ".." || it.toString().isBlank() }
        ) { "Upload path must be relative to the library" }
        val requestedPath = rawPath.normalize()
        require(requestedPath.nameCount > 0 && requestedPath.none { it.toString() == "." || it.toString().isBlank() }) {
            "Upload path must name a file inside the library"
        }
        val folder = requireNotNull(mediaFolderService.getMusicFolderById(libraryId.toInt(), true, true)) {
            "Library does not exist"
        }
        val root = folder.path.toRealPath()
        var parent = root
        val parentSegments = requestedPath.parent?.toList().orEmpty()
        parentSegments.forEach { segment ->
            parent = parent.resolve(segment.toString())
            if (Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) {
                require(!Files.isSymbolicLink(parent) && Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) {
                    "Upload path contains a non-directory or symbolic link"
                }
            } else {
                Files.createDirectory(parent)
            }
            require(parent.toRealPath().startsWith(root)) { "Upload path is outside the library" }
        }
        val target = parent.resolve(requestedPath.fileName.toString()).normalize()
        require(target.startsWith(root) && !Files.isSymbolicLink(target)) { "Upload path is outside the library" }
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            throw FileAlreadyExistsException(target.toString())
        }
        val temporary = Files.createTempFile(parent, ".kordinator-upload-", ".tmp")
        try {
            var total = 0L
            input.use { source ->
                Files.newOutputStream(temporary).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_UPLOAD_BYTES) { "Upload exceeds the 2 GiB limit" }
                        output.write(buffer, 0, count)
                    }
                }
            }
            require(parent.toRealPath().startsWith(root) && !Files.isSymbolicLink(target)) {
                "Upload path changed while writing"
            }
            Files.move(temporary, target)
            return StandaloneUploadedFile(root.relativize(target).toString().replace('\\', '/'), total)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    fun artwork(libraryId: Long, relativePath: String): StandaloneArtwork? {
        val track = streamFile(libraryId, relativePath) ?: return null
        val directory = track.path.parent
        for (candidateName in COVER_FILE_NAMES) {
            val candidate = directory.resolve(candidateName)
            if (!Files.isRegularFile(candidate) || Files.isSymbolicLink(candidate)) continue
            if (Files.size(candidate) > MAX_ARTWORK_BYTES) continue
            val bytes = Files.readAllBytes(candidate)
            val contentType = imageContentType(bytes) ?: continue
            return StandaloneArtwork(bytes, contentType)
        }

        val embedded = try {
            JaudiotaggerParser.getArtwork(track.path)?.binaryData
        } catch (failure: Exception) {
            LOG.debug("Could not read embedded cover art for {}", relativePath, failure)
            null
        }
        if (embedded != null && embedded.isNotEmpty() && embedded.size <= MAX_ARTWORK_BYTES) {
            imageContentType(embedded)?.let { return StandaloneArtwork(embedded, it) }
        }
        return DEFAULT_COVER_BYTES?.let { StandaloneArtwork(it.copyOf(), "image/jpeg") }
    }

    private fun imageContentType(bytes: ByteArray): String? = try {
        ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { imageInput ->
            val reader = ImageIO.getImageReaders(imageInput).asSequence().firstOrNull() ?: return null
            when (reader.formatName.lowercase()) {
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "gif" -> "image/gif"
                "bmp" -> "image/bmp"
                else -> null
            }
        }
    } catch (_: Exception) {
        null
    }

    private fun findScan(scanId: String): LibraryScan? = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT id, library_id, state, tracks_scanned, error_count, started_at, finished_at " +
                "FROM library_scan_job WHERE id = ?",
        ).use { statement ->
            statement.setString(1, scanId)
            statement.executeQuery().use { rows -> if (rows.next()) rows.toScan() else null }
        }
    }

    private fun findLibraryRoot(libraryId: Long): Path? = libraryId
        .takeIf { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }
        ?.toInt()
        ?.let { mediaFolderService.getMusicFolderById(it, true, true)?.path }

    private fun updateProgress(scanId: String, count: Long, errors: Long) {
        dataSource.connection.use { connection ->
            connection.prepareStatement(
                "UPDATE library_scan_job SET tracks_scanned = ?, error_count = ? WHERE id = ?",
            ).use { statement ->
                statement.setLong(1, count)
                statement.setLong(2, errors)
                statement.setString(3, scanId)
                statement.executeUpdate()
            }
        }
    }

    private fun updateState(scanId: String, state: String) {
        dataSource.connection.use { connection ->
            connection.prepareStatement("UPDATE library_scan_job SET state = ?, started_at = ? WHERE id = ?").use { statement ->
                statement.setString(1, state)
                statement.setTimestamp(2, Timestamp.from(Instant.now()))
                statement.setString(3, scanId)
                statement.executeUpdate()
            }
        }
    }

    private fun finish(scanId: String, state: String, count: Long, errors: Long) {
        dataSource.connection.use { connection ->
            connection.prepareStatement(
                "UPDATE library_scan_job SET state = ?, tracks_scanned = ?, error_count = ?, finished_at = ? WHERE id = ?",
            ).use { statement ->
                statement.setString(1, state)
                statement.setLong(2, count)
                statement.setLong(3, errors)
                statement.setTimestamp(4, Timestamp.from(Instant.now()))
                statement.setString(5, scanId)
                statement.executeUpdate()
            }
        }
    }

    private fun ResultSet.toScan() = LibraryScan(
        getString("id"), getLong("library_id"), getString("state"), getLong("tracks_scanned"), getLong("error_count"),
        getTimestamp("started_at").toInstant(), getTimestamp("finished_at")?.toInstant(),
    )

    private companion object {
        const val MAX_UPLOAD_BYTES = 2L * 1024 * 1024 * 1024
        val LOG = LoggerFactory.getLogger(StandaloneLibraryScanService::class.java)
        const val CORE_SCAN_TIMEOUT_NANOS = 21_600_000_000_000L
        const val CORE_SCAN_POLL_MILLIS = 100L
        val MIME_TYPES = mapOf("mp3" to "audio/mpeg", "flac" to "audio/flac", "ogg" to "audio/ogg", "opus" to "audio/ogg", "m4a" to "audio/mp4")
        val COVER_FILE_NAMES = listOf(
            "cover.jpg", "cover.jpeg", "cover.png",
            "folder.jpg", "folder.jpeg", "folder.png",
            "front.jpg", "front.jpeg", "front.png",
            "albumart.jpg", "albumart.jpeg", "albumart.png",
        )
        const val MAX_ARTWORK_BYTES = 20L * 1024 * 1024
        val DEFAULT_COVER_BYTES: ByteArray? by lazy {
            StandaloneLibraryScanService::class.java
                .getResourceAsStream("/su/nnedition/kord/controller/default_cover.jpg")
                ?.use { it.readBytes() }
                ?.takeIf { it.isNotEmpty() }
        }
    }
}
