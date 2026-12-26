package su.nnedition.kord.service.library.scan

import java.io.InputStream
import java.nio.file.Files
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import org.slf4j.LoggerFactory
import su.nnedition.kord.repository.library.LibraryScanRepository
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.domain.library.CatalogArtwork
import su.nnedition.kord.domain.library.CatalogTrackFile
import su.nnedition.kord.domain.library.LibraryScan
import su.nnedition.kord.domain.library.UploadedLibraryFile
import su.nnedition.kord.service.library.files.LibraryArtworkReader
import su.nnedition.kord.service.library.files.LibraryFiles
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.media.MediaScannerService

/** Хранит задания сканирования для API и делегирует работу единственному исполнителю. */
class LibraryScanService(
    private val jobs: LibraryScanRepository,
    private val mediaFolderService: MediaFolderService,
    mediaFileService: MediaFileService,
    private val mediaScannerService: MediaScannerService,
) {
    private val files = LibraryFiles(mediaFolderService)
    private val artworkReader = LibraryArtworkReader(mediaFileService)

    init {
        jobs.recoverInterruptedScans()
    }

    @Synchronized
    fun enqueue(libraryId: Long): LibraryScan {
        val musicFolder = libraryId.takeIf { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }?.toInt()?.let {
            mediaFolderService.getMusicFolderById(it, true, true)
        }
        require(musicFolder != null && musicFolder.id?.toLong() == libraryId) { "Library does not exist" }

        val id = UUID.randomUUID().toString()
        val now = Instant.now()
        jobs.enqueue(id, libraryId, now)
        return LibraryScan(id, libraryId, "QUEUED", 0, 0, now, null)
    }

    /** Синхронизация с постановкой задания и снимком путей при начале глобального сканирования. */
    @Synchronized
    internal fun <T> withMutationLock(action: () -> T): T = synchronized(mediaScannerService, action)

    internal fun hasActiveScan(libraryId: Int): Boolean = mediaScannerService.isScanning(libraryId) ||
        jobs.hasActiveJob(libraryId.toLong())

    fun run(scanId: String): LibraryScan? {
        if (!jobs.claim(scanId)) return null
        val scan = jobs.findScan(scanId) ?: return null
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
                            jobs.updateProgress(scanId, current.first, current.second)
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
            jobs.finish(scanId, state, progress.first, progress.second + if (state == "FAILED") 1 else 0)
            return jobs.findScan(scanId)
        } finally {
            if (interrupted) Thread.currentThread().interrupt()
        }
    }

    private fun remainingNanos(deadline: Long): Long = (deadline - System.nanoTime()).also {
        check(it > 0) { "Media library scan did not finish before timeout" }
    }

    fun latestScan(libraryId: Long): LibraryScan? = jobs.latestScan(libraryId)

    fun streamFile(libraryId: Long, relativePath: String): CatalogTrackFile? =
        files.streamFile(libraryId, relativePath)

    fun uploadFile(libraryId: Long, relativePath: String, input: InputStream): UploadedLibraryFile =
        files.uploadFile(libraryId, relativePath, input)

    fun artwork(libraryId: Long, relativePath: String): CatalogArtwork? =
        files.streamFile(libraryId, relativePath)?.let { artworkReader.read(it, relativePath) }

    private fun findLibrary(libraryId: Long): MusicFolder? = libraryId
        .takeIf { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }
        ?.toInt()
        ?.let { mediaFolderService.getMusicFolderById(it, true, true) }

    private companion object {
        val LOG = LoggerFactory.getLogger(LibraryScanService::class.java)!!
        const val CORE_SCAN_TIMEOUT_NANOS = 21_600_000_000_000L
        val PROGRESS_INTERVAL_NANOS = TimeUnit.MILLISECONDS.toNanos(250)
    }
}
