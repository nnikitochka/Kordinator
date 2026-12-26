package su.nnedition.kord.service.library.scan

import java.io.InputStream
import java.nio.file.Files
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.sql.DataSource
import org.slf4j.LoggerFactory
import su.nnedition.kord.domain.library.UploadedLibraryFile
import su.nnedition.kord.domain.library.LibraryScan
import su.nnedition.kord.domain.library.CatalogTrackFile
import su.nnedition.kord.domain.library.CatalogArtwork
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.service.library.files.LibraryArtworkReader
import su.nnedition.kord.service.library.files.LibraryFiles
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.media.MediaScannerService

/** Хранит задания сканирования для API и делегирует работу единственному исполнителю. */
class LibraryScanService(
    private val dataSource: DataSource,
    private val mediaFolderService: MediaFolderService,
    mediaFileService: MediaFileService,
    private val mediaScannerService: MediaScannerService,
) {
    private val files = LibraryFiles(mediaFolderService)
    private val artworkReader = LibraryArtworkReader(mediaFileService)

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

    fun streamFile(libraryId: Long, relativePath: String): CatalogTrackFile? =
        files.streamFile(libraryId, relativePath)

    fun uploadFile(libraryId: Long, relativePath: String, input: InputStream): UploadedLibraryFile =
        files.uploadFile(libraryId, relativePath, input)

    fun artwork(libraryId: Long, relativePath: String): CatalogArtwork? =
        files.streamFile(libraryId, relativePath)?.let { artworkReader.read(it, relativePath) }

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
        val LOG = LoggerFactory.getLogger(LibraryScanService::class.java)!!
        const val CORE_SCAN_TIMEOUT_NANOS = 21_600_000_000_000L
        val PROGRESS_INTERVAL_NANOS = TimeUnit.MILLISECONDS.toNanos(250)
    }
}
