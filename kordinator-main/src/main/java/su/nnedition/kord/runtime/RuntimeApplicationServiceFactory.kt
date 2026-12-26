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

/** Constructors for application services outside the persistence, media and playback factories. */
object RuntimeApplicationServiceFactory {
    @JvmStatic
    fun createServerInfoService(versionService: su.nnedition.kord.service.VersionService,
                                settingsService: SettingsService) = ServerInfoService(versionService, settingsService)

    @JvmStatic
    fun createStatusService(mediaFileService: MediaFileService, mediaFolderService: MediaFolderService,
                            settingsService: SettingsService, taskSchedulingService: TaskSchedulingService) =
        StatusService(mediaFileService, mediaFolderService, settingsService, taskSchedulingService)

    @JvmStatic
    fun createDatabaseService(settingsService: SettingsService, databaseDao: DatabaseDao,
                              taskSchedulingService: TaskSchedulingService, accountSource: DataSource?) =
        DatabaseService(settingsService, databaseDao.withAccounts(accountSource), taskSchedulingService)

    @JvmStatic
    fun createLastFmService(mediaFileDao: MediaFileDao, mediaFileService: MediaFileService,
                            artistDao: ArtistDao) = LastFmService(mediaFileDao, mediaFileService, artistDao)

    @JvmStatic
    fun createCaptionService(mediaFileService: MediaFileService, mediaFolderService: MediaFolderService,
                             settingsService: SettingsService,
                             parserFactory: su.nnedition.kord.service.metadata.MetaDataParserFactory) =
        CaptionService(mediaFileService, mediaFolderService, settingsService, parserFactory)

}
