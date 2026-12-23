package su.nnedition.kord.service.library.scan

import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.media.MediaScannerService
import su.nnedition.kord.service.media.selectCoverArt
import su.nnedition.kord.service.metadata.JaudiotaggerParser
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.LinkOption
import java.sql.Connection
import java.sql.ResultSet
import javax.imageio.ImageIO
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.sql.DataSource

/** Хранит задания сканирования для API и делегирует работу единственному исполнителю. */
class LibraryScanService(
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
            require(!connection.hasActiveJob(libraryId)) { "Library scan is already running" }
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

    /** Синхронизация с постановкой задания и снимком путей при начале глобального сканирования. */
    @Synchronized
    internal fun <T> withMutationLock(action: () -> T): T = synchronized(mediaScannerService, action)

    internal fun hasActiveScan(libraryId: Int): Boolean = mediaScannerService.isScanning(libraryId) ||
        dataSource.connection.use { it.hasActiveJob(libraryId.toLong()) }

    private fun Connection.hasActiveJob(libraryId: Long): Boolean = prepareStatement(
        "SELECT 1 FROM library_scan_job WHERE library_id = ? AND state IN ('QUEUED', 'RUNNING')",
    ).use { statement ->
        statement.setLong(1, libraryId)
        statement.executeQuery().use { it.next() }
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

    fun run(scanId: String): LibraryScan? {
        if (!claim(scanId)) return null
        val scan = findScan(scanId) ?: return null
        val folderId = scan.libraryId.toInt()
        var progress = 0L to 0L
        var state = "COMPLETED"
        var interrupted = false

        try {
            val folder = requireNotNull(findLibrary(scan.libraryId)) { "Library does not exist" }
            check(folder.isEnabled() && Files.isDirectory(folder.path)) { "Library root is unavailable" }

            val deadline = System.nanoTime() + CORE_SCAN_TIMEOUT_NANOS
            var coreScan = mediaScannerService.startOrJoinScan(automatic = false)
            if (!coreScan.includes(folder)) {
                // Уже начатый проход мог не увидеть новую библиотеку или её новый путь.
                coreScan.completion.handle { _, _ -> Unit }.get(remainingNanos(deadline), TimeUnit.NANOSECONDS)
                coreScan = mediaScannerService.startOrJoinScan(automatic = false)
                check(coreScan.includes(folder)) { "Library is not included in the media scan" }
            }

            try {
                while (true) {
                    try {
                        coreScan.completion.get(minOf(remainingNanos(deadline), PROGRESS_INTERVAL_NANOS), TimeUnit.NANOSECONDS)
                        break
                    } catch (_: TimeoutException) {
                        val current = coreScan.progress(folderId)
                        if (current != progress) {
                            updateProgress(scanId, current.first, current.second)
                            progress = current
                        }
                    }
                }
            } finally {
                progress = coreScan.progress(folderId)
            }
            check(findLibrary(scan.libraryId)?.path == folder.path) { "Library changed while scanning" }
        } catch (failure: Exception) {
            LOG.error("Music scan {} failed", scanId, failure)
            interrupted = failure is InterruptedException
            state = "FAILED"
        }

        try {
            finish(scanId, state, progress.first, progress.second + if (state == "FAILED") 1 else 0)
            return findScan(scanId)
        } finally {
            if (interrupted) Thread.currentThread().interrupt()
        }
    }

    private fun remainingNanos(deadline: Long): Long = (deadline - System.nanoTime()).also {
        check(it > 0) { "Media library scan did not finish before timeout" }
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

    fun streamFile(libraryId: Long, relativePath: String): CatalogTrackFile? {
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
            CatalogTrackFile(file, Files.size(file), contentType)
        } catch (_: Exception) {
            null
        }
    }

    fun uploadFile(libraryId: Long, relativePath: String, input: InputStream): UploadedLibraryFile {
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
            return UploadedLibraryFile(root.relativize(target).toString().replace('\\', '/'), total)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    fun artwork(libraryId: Long, relativePath: String): CatalogArtwork? {
        val track = streamFile(libraryId, relativePath) ?: return null
        val settings = mediaFileService.settingsService
        val cover = selectCoverArt(
            settings.getCoverArtSource(),
            settings.getCoverArtFileTypesSet(),
            files = {
                try {
                    Files.list(track.path.parent).use { it.toList() }
                } catch (_: IOException) {
                    emptyList()
                }
            },
            tagCandidates = { sequenceOf(track.path) },
            fromFile = ::readCoverFile,
            fromTag = { file ->
                try {
                    JaudiotaggerParser.getArtwork(file)?.binaryData?.let(::validateArtwork)
                } catch (failure: Exception) {
                    LOG.debug("Could not read embedded cover art for {}", relativePath, failure)
                    null
                }
            },
        )
        return cover ?: DEFAULT_COVER_BYTES?.let { CatalogArtwork(it.copyOf(), "image/jpeg") }
    }

    private fun readCoverFile(file: Path): CatalogArtwork? = try {
        if (Files.size(file) > MAX_ARTWORK_BYTES) null else {
            Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS).use { input ->
                validateArtwork(input.readNBytes(MAX_ARTWORK_BYTES.toInt() + 1))
            }
        }
    } catch (_: IOException) {
        null
    }

    private fun validateArtwork(bytes: ByteArray): CatalogArtwork? {
        if (bytes.isEmpty() || bytes.size > MAX_ARTWORK_BYTES) return null
        return imageContentType(bytes)?.let { CatalogArtwork(bytes, it) }
    }

    private fun imageContentType(bytes: ByteArray): String? = try {
        ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { imageInput ->
            val reader = ImageIO.getImageReaders(imageInput).asSequence().firstOrNull() ?: return null
            try {
                when (reader.formatName.lowercase()) {
                    "jpg", "jpeg" -> "image/jpeg"
                    "png" -> "image/png"
                    "gif" -> "image/gif"
                    "bmp" -> "image/bmp"
                    else -> null
                }
            } finally {
                reader.dispose()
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

    private fun findLibrary(libraryId: Long): MusicFolder? = libraryId
        .takeIf { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }
        ?.toInt()
        ?.let { mediaFolderService.getMusicFolderById(it, true, true) }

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

    private fun claim(scanId: String): Boolean = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "UPDATE library_scan_job SET state = 'RUNNING', started_at = ? WHERE id = ? AND state = 'QUEUED'",
        ).use { statement ->
            statement.setTimestamp(1, Timestamp.from(Instant.now()))
            statement.setString(2, scanId)
            statement.executeUpdate() == 1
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
        val LOG = LoggerFactory.getLogger(LibraryScanService::class.java)!!
        const val CORE_SCAN_TIMEOUT_NANOS = 21_600_000_000_000L
        val PROGRESS_INTERVAL_NANOS = TimeUnit.MILLISECONDS.toNanos(250)
        val MIME_TYPES = mapOf("mp3" to "audio/mpeg", "flac" to "audio/flac", "ogg" to "audio/ogg", "opus" to "audio/ogg", "m4a" to "audio/mp4")
        const val MAX_ARTWORK_BYTES = 20L * 1024 * 1024
        val DEFAULT_COVER_BYTES: ByteArray? by lazy {
            LibraryScanService::class.java
                .getResourceAsStream("/su/nnedition/kord/controller/default_cover.jpg")
                ?.use { it.readBytes() }
                ?.takeIf { it.isNotEmpty() }
        }
    }
}
