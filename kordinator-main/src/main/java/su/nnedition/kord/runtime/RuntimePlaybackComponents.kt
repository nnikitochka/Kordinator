package su.nnedition.kord.runtime

import su.nnedition.kord.dao.PlayerDaoPlayQueueFactory
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.PlayerService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.StatusService
import su.nnedition.kord.service.transcoding.TranscodingService
import su.nnedition.kord.repository.playback.PlayerRepository
import su.nnedition.kord.repository.playback.TranscodingRepository

/** Граница создания компонентов воспроизведения, принадлежащих одному экземпляру среды выполнения. */
interface RuntimePlaybackComponents {
    @Throws(Exception::class)
    fun createPlayerDao(): PlayerRepository

    fun createPlayerDaoPlayQueueFactory(): PlayerDaoPlayQueueFactory

    fun createTranscodingService(
        transcodingDao: TranscodingRepository,
        settingsService: SettingsService,
        mediaFolderService: MediaFolderService,
    ): TranscodingService

    fun createTranscodingService(
        transcodingDao: TranscodingRepository,
        settingsService: SettingsService,
        mediaFolderService: MediaFolderService,
        playerServiceSupplier: java.util.function.Supplier<PlayerService>,
    ): TranscodingService

    fun createPlayerService(
        playerDao: PlayerRepository,
        statusService: StatusService,
        transcodingService: TranscodingService,
    ): PlayerService
}
