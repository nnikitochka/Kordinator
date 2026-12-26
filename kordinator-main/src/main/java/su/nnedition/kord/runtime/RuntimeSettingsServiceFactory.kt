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
import su.nnedition.kord.repository.settings.LocalUserSettingsRepository

/** Конструкторы сервисов пользовательских настроек и управления настройками. */
object RuntimeSettingsServiceFactory {
    @JvmStatic
    fun createSettingsService(
        userSettingsStore: LocalUserSettingsRepository,
        configuration: RuntimeConfiguration,
        propertiesService: ConfigurationPropertiesService,
    ) = SettingsService(userSettingsStore, configuration, propertiesService)

    @JvmStatic
    fun createGeneralSettingsAdministrationService(settingsService: SettingsService) =
        GeneralSettingsAdministrationService(settingsService)

    @JvmStatic
    fun createMusicFolderAdministrationService(
        settingsService: SettingsService,
        mediaScannerService: MediaScannerService,
        mediaFolderService: MediaFolderService,
        artistDao: ArtistRepository,
        albumDao: AlbumRepository,
        mediaFileDao: MediaFileRepository,
        indexManager: IndexManager,
        coverArtService: CoverArtService,
    ) = MusicFolderAdministrationService(
        settingsService, mediaScannerService, mediaFolderService, artistDao, albumDao,
        mediaFileDao, indexManager, coverArtService,
    )

    @JvmStatic
    fun createCoverArtAccentColorBackfill(coverArtService: CoverArtService) =
        CoverArtAccentColorBackfill(coverArtService)
}
