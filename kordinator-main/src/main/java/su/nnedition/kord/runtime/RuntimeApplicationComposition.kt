package su.nnedition.kord.runtime

import su.nnedition.kord.repository.database.DatabaseRepository
import su.nnedition.kord.service.CaptionService
import su.nnedition.kord.service.DatabaseService
import su.nnedition.kord.service.lastfm.LastFmService
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.ServerInfoService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.StatusService
import su.nnedition.kord.service.TaskSchedulingService
import su.nnedition.kord.service.VersionService
import su.nnedition.kord.service.metadata.MetaDataParserFactory
import su.nnedition.kord.repository.media.ArtistRepository
import su.nnedition.kord.repository.media.MediaFileRepository

/** Лениво собирает компоненты приложения под общей блокировкой среды выполнения. */
internal class RuntimeApplicationComposition(private val context: RuntimeCompositionContext) : RuntimeApplicationComponents {
    private var versionService: VersionService? = null
    private var serverInfoService: ServerInfoService? = null
    private var statusService: StatusService? = null
    private var databaseService: DatabaseService? = null
    private var lastFmService: LastFmService? = null
    private var captionService: CaptionService? = null

    @Throws(java.io.IOException::class)
    override fun createVersionService(): VersionService = synchronized(context.lock) {
        if (versionService == null) {
            versionService = VersionService()
        }
        return@synchronized versionService!!
    }

    override fun createServerInfoService(
        versions: VersionService,
        settingsService: SettingsService,
    ): ServerInfoService = synchronized(context.lock) {
        if (serverInfoService == null) {
            serverInfoService = ServerInfoService(versions, settingsService)
        }
        return@synchronized serverInfoService!!
    }

    override fun createStatusService(
        mediaFileService: MediaFileService,
        mediaFolderService: MediaFolderService,
        settingsService: SettingsService,
        taskSchedulingService: TaskSchedulingService,
    ): StatusService = synchronized(context.lock) {
        if (statusService == null) {
            statusService = StatusService(
                    mediaFileService, mediaFolderService, settingsService, taskSchedulingService)
            statusService!!.cleanup()
        }
        return@synchronized statusService!!
    }

    override fun createDatabaseService(
        settingsService: SettingsService,
        databaseDao: DatabaseRepository,
        taskSchedulingService: TaskSchedulingService,
    ): DatabaseService = synchronized(context.lock) {
        if (databaseService == null) {
            databaseService = DatabaseService(
                settingsService, databaseDao, taskSchedulingService, context.configuration,
            ).also { it.init() }
        }
        return@synchronized databaseService!!
    }

    override fun createLastFmService(
        mediaFileDao: MediaFileRepository,
        mediaFileService: MediaFileService,
        artistDao: ArtistRepository,
    ): LastFmService = synchronized(context.lock) {
        if (lastFmService == null) {
            lastFmService = LastFmService(mediaFileDao, mediaFileService, artistDao).also {
                it.init(context.configuration.kordinatorHome)
            }
        }
        return@synchronized lastFmService!!
    }

    override fun createCaptionService(
        mediaFileService: MediaFileService,
        mediaFolderService: MediaFolderService,
        settingsService: SettingsService,
        metaDataParserFactory: MetaDataParserFactory,
    ): CaptionService = synchronized(context.lock) {
        if (captionService == null) {
            captionService = CaptionService(
                mediaFileService, mediaFolderService, settingsService, metaDataParserFactory, context.transcodingTools,
            )
        }
        return@synchronized captionService!!
    }
}
