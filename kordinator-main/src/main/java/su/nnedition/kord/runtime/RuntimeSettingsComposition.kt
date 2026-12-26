package su.nnedition.kord.runtime

import su.nnedition.kord.service.ConfigurationPropertiesService
import su.nnedition.kord.service.CoverArtAccentColorBackfill
import su.nnedition.kord.service.CoverArtService
import su.nnedition.kord.service.GeneralSettingsAdministrationService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.media.MediaScannerService
import su.nnedition.kord.service.MusicFolderAdministrationService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.search.IndexManager
import su.nnedition.kord.repository.media.AlbumRepository
import su.nnedition.kord.repository.media.ArtistRepository
import su.nnedition.kord.repository.media.MediaFileRepository

/** Лениво собирает компоненты настроек под общей блокировкой среды выполнения. */
internal class RuntimeSettingsComposition(private val context: RuntimeCompositionContext) : RuntimeSettingsComponents {
    private var configurationPropertiesService: ConfigurationPropertiesService? = null
    private var settingsService: SettingsService? = null
    private var generalSettingsAdministrationService: GeneralSettingsAdministrationService? = null
    private var musicFolderAdministrationService: MusicFolderAdministrationService? = null
    private var coverArtAccentColorBackfill: CoverArtAccentColorBackfill? = null

    override fun createConfigurationPropertiesService(): ConfigurationPropertiesService = synchronized(context.lock) {
        if (configurationPropertiesService == null) {
            configurationPropertiesService = ConfigurationPropertiesService(context.configuration.kordinatorHome)
        }
        return@synchronized configurationPropertiesService!!
    }

    override fun createSettingsService(): SettingsService = synchronized(context.lock) {
        if (settingsService == null) {
            settingsService = RuntimeSettingsServiceFactory.createSettingsService(
                    context.persistence.userSettings(), context.configuration,
                    createConfigurationPropertiesService())
            settingsService!!.init()
        }
        return@synchronized settingsService!!
    }

    override fun createGeneralSettingsAdministrationService(
        settingsService: SettingsService,
    ): GeneralSettingsAdministrationService = synchronized(context.lock) {
        if (generalSettingsAdministrationService == null) {
            generalSettingsAdministrationService = RuntimeSettingsServiceFactory.createGeneralSettingsAdministrationService(
                    settingsService)
        }
        return@synchronized generalSettingsAdministrationService!!
    }

    override fun createMusicFolderAdministrationService(
        settingsService: SettingsService,
        mediaScannerService: MediaScannerService,
        mediaFolderService: MediaFolderService,
        artistDao: ArtistRepository,
        albumDao: AlbumRepository,
        mediaFileDao: MediaFileRepository,
        indexManager: IndexManager,
        coverArtService: CoverArtService,
    ): MusicFolderAdministrationService = synchronized(context.lock) {
        if (musicFolderAdministrationService == null) {
            musicFolderAdministrationService = RuntimeSettingsServiceFactory.createMusicFolderAdministrationService(
                    settingsService, mediaScannerService, mediaFolderService, artistDao, albumDao, mediaFileDao,
                    indexManager, coverArtService)
        }
        return@synchronized musicFolderAdministrationService!!
    }

    override fun createCoverArtAccentColorBackfill(
        coverArtService: CoverArtService,
    ): CoverArtAccentColorBackfill = synchronized(context.lock) {
        if (coverArtAccentColorBackfill == null) {
            coverArtAccentColorBackfill = RuntimeSettingsServiceFactory.createCoverArtAccentColorBackfill(coverArtService)
            context.lifecycleRegistry.registerStartup("coverArtAccentColorBackfill",
                    { coverArtAccentColorBackfill!!.backfillAccentColors() })
        }
        return@synchronized coverArtAccentColorBackfill!!
    }
}
