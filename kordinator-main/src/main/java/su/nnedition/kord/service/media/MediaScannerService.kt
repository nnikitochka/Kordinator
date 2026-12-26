package su.nnedition.kord.service.media

import su.nnedition.kord.repository.media.AlbumRepository
import su.nnedition.kord.audit.AuditEvent
import su.nnedition.kord.audit.AuditEventRecorder
import su.nnedition.kord.audit.AuditResult
import su.nnedition.kord.audit.InitiatorType
import su.nnedition.kord.repository.media.ArtistRepository
import su.nnedition.kord.repository.media.MediaFileRepository
import su.nnedition.kord.domain.MediaLibraryStatistics
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.service.CoverArtService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.TaskSchedulingService
import su.nnedition.kord.service.search.IndexManager
import org.slf4j.LoggerFactory
import java.nio.file.Paths
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ForkJoinPool
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/** Координирует запланированные и асинхронные сканирования медиабиблиотеки. */
class MediaScannerService @JvmOverloads constructor(
    settingsService: SettingsService,
    private val indexManager: IndexManager,
    mediaFileService: MediaFileService,
    private val mediaFolderService: MediaFolderService,
    private val coverArtService: CoverArtService,
    mediaFileDao: MediaFileRepository,
    artistDao: ArtistRepository,
    albumDao: AlbumRepository,
    private val taskService: TaskSchedulingService,
    private val scannerParallelism: Int,
    private val auditEventRecorder: AuditEventRecorder? = null,
) {
    private var settings = settingsService
    private var mediaFiles = mediaFileService
    private var mediaFilesDao = mediaFileDao
    private var artistsDao = artistDao
    private var albumsDao = albumDao
    @Volatile private var activeScan: MediaLibraryScanRun? = null
    private val scanCounter = AtomicInteger(0)
    val scanCount: Int get() = scanCounter.get()

    fun init() {
        indexManager.initializeIndexDirectory()
        schedule()
    }

    @Synchronized
    fun schedule() {
        val daysBetween = settings.getIndexCreationInterval()
        val hour = settings.getIndexCreationHour()
        if (daysBetween == -1) {
            log.info("Automatic media scanning disabled.")
            taskService.unscheduleTask(TASK_NAME)
            return
        }

        val now = LocalDateTime.now()
        var nextRun = now.withHour(hour).withMinute(0).withSecond(0)
        if (now.isAfter(nextRun)) nextRun = nextRun.plusDays(1)
        val initialDelayMillis = ChronoUnit.MILLIS.between(now, nextRun)
        val firstTime = Instant.now().plusMillis(initialDelayMillis)
        taskService.scheduleAtFixedRate(TASK_NAME, this::scanLibrary, firstTime, Duration.ofDays(daysBetween.toLong()), true)
        log.info("Automatic media library scanning scheduled to run every {} day(s), starting at {}", daysBetween, nextRun)

        if (neverScanned()) {
            log.info("Media library never scanned. Doing it now.")
            scanLibrary()
        }
    }

    fun neverScanned(): Boolean = indexManager.getStatistics() == null

    val isScanning: Boolean get() = activeScan != null

    internal fun isScanning(folderId: Int): Boolean = activeScan?.includes(folderId) == true

    fun scanLibrary() {
        try {
            startOrJoinScan(automatic = true)
        } catch (failure: Exception) {
            // Ошибка снимка папок при первом автозапуске не должна останавливать приложение.
            log.error("Failed to start the automatic media library scan.", failure)
            val operationId = UUID.randomUUID().toString()
            recordAutomaticScan(operationId, "started", AuditResult.SUCCESS)
            recordAutomaticScan(operationId, "failed", AuditResult.FAILURE, entriesScanned = 0)
        }
    }

    @Synchronized
    internal fun startOrJoinScan(automatic: Boolean): MediaLibraryScanRun {
        activeScan?.let { return it }

        // Снимок нужен, чтобы запрос к новому пути не принял результат старого прохода.
        val folders = mediaFolderService.getAllMusicFolders().map { folder ->
            MusicFolder(folder.id, folder.path, folder.name, folder.type, folder.isEnabled(), folder.changed)
        }
        val scan = MediaLibraryScanRun(folders)
        val pool = ForkJoinPool(scannerParallelism, MEDIA_SCANNER_THREAD_FACTORY, null, true)
        val operationId = UUID.randomUUID().toString()
        activeScan = scan
        CompletableFuture.runAsync({
            if (automatic) recordAutomaticScan(operationId, "started", AuditResult.SUCCESS)
            doScanLibrary(pool, folders, scan)
        }, pool).whenComplete { _, failure ->
            pool.shutdown()
            if (automatic) {
                if (failure == null) recordAutomaticScan(operationId, "completed", AuditResult.SUCCESS)
                else recordAutomaticScan(operationId, "failed", AuditResult.FAILURE)
            }
            synchronized(this) {
                activeScan = null
                if (failure == null) scan.completion.complete(Unit)
                else scan.completion.completeExceptionally(failure)
            }
        }
        return scan
    }

    private fun recordAutomaticScan(
        operationId: String,
        action: String,
        result: AuditResult,
        entriesScanned: Int = scanCounter.get(),
    ) {
        runCatching {
            auditEventRecorder?.record(
                AuditEvent(
                    category = "scan",
                    action = "automatic_$action",
                    initiatorType = InitiatorType.AUTOMATIC,
                    targetType = "library",
                    result = result,
                    summary = "Automatic media library scan $action",
                    details = if (action == "started") emptyMap() else mapOf("entriesScanned" to entriesScanned.toString()),
                    operationId = operationId,
                )
            )
        }.onFailure { log.warn("Could not record automatic media scan outcome", it) }
    }

    private fun doScanLibrary(pool: ForkJoinPool, folders: List<MusicFolder>, scan: MediaLibraryScanRun) {
        log.info("Starting to scan media library.")
        val statistics = MediaLibraryStatistics()
        log.debug("New last scan date is {}", statistics.getScanDate())
        var failure: Throwable? = null
        var indexingStarted = false
        try {
            scanCounter.set(0)
            mediaFiles.setMemoryCacheEnabled(false)
            indexManager.startIndexing(rebuildLyrics = true)
            indexingStarted = true

            val state = MediaLibraryScanState(statistics)
            val foldersById = folders.associateBy { requireNotNull(it.id) }
            val worker = MediaLibraryScanWorker(
                mediaFiles, indexManager, settings, coverArtService, albumsDao, artistsDao, scanCounter
            )
            folders.parallelStream().forEach { folder ->
                val root = requireNotNull(mediaFiles.getMediaFile(Paths.get(""), folder, false)) {
                    "Music folder root is unavailable"
                }
                worker.scan(root, folder, state) { file ->
                    scan.trackVisited(requireNotNull(folder.id), file.relativePath)
                }
            }

            log.info("Scanned media library with {} entries.", scanCounter.get())
            statistics.incrementArtists(state.albumCounts.size)
            statistics.incrementAlbums(state.albumCounts.values.parallelStream().mapToInt(AtomicInteger::get).sum())

            MediaLibraryScanPersistence(albumsDao, artistsDao, mediaFilesDao, indexManager, coverArtService)
                .persist(state, foldersById, pool)

            if (settings.getClearFullScanSettingAfterScan()) {
                settings.setClearFullScanSettingAfterScan(null as Boolean?)
                settings.setFullScan(null)
                settings.save()
            }
        } catch (error: Throwable) {
            failure = error
        } finally {
            mediaFiles.setMemoryCacheEnabled(true)
            try {
                if (indexingStarted) indexManager.stopIndexing(statistics, failure == null)
            } catch (error: Throwable) {
                failure?.addSuppressed(error) ?: run { failure = error }
            }
            log.info("Media library scan took {}s", ChronoUnit.SECONDS.between(statistics.getScanDate(), Instant.now()))
        }
        failure?.let {
            log.error("Failed to scan media library.", it)
            throw it
        }
        log.info("Completed media library scan.")
    }

    fun setSettingsService(settingsService: SettingsService) {
        settings = settingsService
    }

    fun setMediaFileService(mediaFileService: MediaFileService) {
        mediaFiles = mediaFileService
    }

    fun setMediaFileDao(mediaFileDao: MediaFileRepository) {
        mediaFilesDao = mediaFileDao
    }

    fun setArtistDao(artistDao: ArtistRepository) {
        artistsDao = artistDao
    }

    fun setAlbumDao(albumDao: AlbumRepository) {
        albumsDao = albumDao
    }

    companion object {
        private const val TASK_NAME = "mediascanner-IndexingTask"
        private val log = LoggerFactory.getLogger(MediaScannerService::class.java)
        private val MEDIA_SCANNER_THREAD_FACTORY = ForkJoinPool.ForkJoinWorkerThreadFactory { pool ->
            ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool).apply {
                name = "MediaLibraryScanner-$poolIndex"
                priority = Thread.MIN_PRIORITY
            }
        }
    }
}
