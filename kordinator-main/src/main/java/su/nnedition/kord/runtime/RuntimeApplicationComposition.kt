package su.nnedition.kord.runtime

import javax.sql.DataSource
import su.nnedition.kord.dao.ArtistDao
import su.nnedition.kord.dao.DatabaseDao
import su.nnedition.kord.dao.MediaFileDao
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

/** Lazily assembles application components under the shared runtime lock. */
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
            serverInfoService = RuntimeApplicationServiceFactory.createServerInfoService(versions, settingsService)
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
            statusService = RuntimeApplicationServiceFactory.createStatusService(
                    mediaFileService, mediaFolderService, settingsService, taskSchedulingService)
            statusService!!.cleanup()
        }
        return@synchronized statusService!!
    }

    override fun createDatabaseService(
        settingsService: SettingsService,
        databaseDao: DatabaseDao,
        taskSchedulingService: TaskSchedulingService,
        accountSource: DataSource?,
    ): DatabaseService = synchronized(context.lock) {
        if (databaseService == null) {
            databaseService = RuntimeApplicationServiceFactory.createDatabaseService(
                    settingsService, databaseDao, taskSchedulingService, accountSource)
            databaseService!!.init()
        }
        return@synchronized databaseService!!
    }

    override fun createLastFmService(
        mediaFileDao: MediaFileDao,
        mediaFileService: MediaFileService,
        artistDao: ArtistDao,
    ): LastFmService = synchronized(context.lock) {
        if (lastFmService == null) {
            lastFmService = RuntimeApplicationServiceFactory.createLastFmService(mediaFileDao, mediaFileService, artistDao)
            lastFmService!!.init()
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
            captionService = RuntimeApplicationServiceFactory.createCaptionService(
                    mediaFileService, mediaFolderService, settingsService, metaDataParserFactory)
        }
        return@synchronized captionService!!
    }
}
