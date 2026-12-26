package su.nnedition.kord.runtime

import su.nnedition.kord.service.transcoding.TranscodingTools
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.PlayerService
import su.nnedition.kord.service.PlayerQueueRegistry
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.StatusService
import su.nnedition.kord.service.transcoding.TranscodingService
import java.util.function.Supplier
import su.nnedition.kord.repository.playback.PlayerRepository
import su.nnedition.kord.repository.playback.TranscodingRepository

/** Создаёт сервисы воспроизведения и транскодирования, используемые графом среды выполнения. */
object RuntimePlaybackServiceFactory {
    @JvmStatic
    fun createTranscodingService(
        transcodingDao: TranscodingRepository,
        settingsService: SettingsService,
        mediaFolderService: MediaFolderService,
        tools: TranscodingTools,
        playerServiceSupplier: Supplier<PlayerService>,
    ): TranscodingService = TranscodingService(
        transcodingDao, settingsService, mediaFolderService, tools, playerServiceSupplier,
    )

    @JvmStatic
    fun createPlayerService(
        playerDao: PlayerRepository,
        statusService: StatusService,
        transcodingService: TranscodingService,
        queueRegistry: PlayerQueueRegistry,
    ): PlayerService = PlayerService(playerDao, statusService, transcodingService, queueRegistry)

}
