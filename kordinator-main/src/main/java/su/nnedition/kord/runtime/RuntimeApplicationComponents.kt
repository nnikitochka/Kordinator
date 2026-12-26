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

/** Граница создания компонентов приложения, принадлежащих одному экземпляру среды выполнения. */
interface RuntimeApplicationComponents {
    @Throws(java.io.IOException::class)
    fun createVersionService(): VersionService

    fun createServerInfoService(
        versions: VersionService,
        settingsService: SettingsService,
    ): ServerInfoService

    fun createStatusService(
        mediaFileService: MediaFileService,
        mediaFolderService: MediaFolderService,
        settingsService: SettingsService,
        taskSchedulingService: TaskSchedulingService,
    ): StatusService

    fun createDatabaseService(
        settingsService: SettingsService,
        databaseDao: DatabaseRepository,
        taskSchedulingService: TaskSchedulingService,
    ): DatabaseService

    fun createLastFmService(
        mediaFileDao: MediaFileRepository,
        mediaFileService: MediaFileService,
        artistDao: ArtistRepository,
    ): LastFmService

    fun createCaptionService(
        mediaFileService: MediaFileService,
        mediaFolderService: MediaFolderService,
        settingsService: SettingsService,
        metaDataParserFactory: MetaDataParserFactory,
    ): CaptionService
}
