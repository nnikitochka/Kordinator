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

/** Граница создания компонентов настроек, принадлежащих одному экземпляру среды выполнения. */
interface RuntimeSettingsComponents {
    fun createConfigurationPropertiesService(): ConfigurationPropertiesService

    fun createSettingsService(): SettingsService

    fun createGeneralSettingsAdministrationService(settingsService: SettingsService): GeneralSettingsAdministrationService

    fun createMusicFolderAdministrationService(
        settingsService: SettingsService,
        mediaScannerService: MediaScannerService,
        mediaFolderService: MediaFolderService,
        artistDao: ArtistRepository,
        albumDao: AlbumRepository,
        mediaFileDao: MediaFileRepository,
        indexManager: IndexManager,
        coverArtService: CoverArtService,
    ): MusicFolderAdministrationService

    fun createCoverArtAccentColorBackfill(
        coverArtService: CoverArtService,
    ): CoverArtAccentColorBackfill
}
