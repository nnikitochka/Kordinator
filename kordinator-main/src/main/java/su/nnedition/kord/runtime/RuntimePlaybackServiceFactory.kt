package su.nnedition.kord.runtime

import su.nnedition.kord.dao.PlayerDao
import su.nnedition.kord.dao.TranscodingDao
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.PlayerService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.StatusService
import su.nnedition.kord.service.transcoding.TranscodingService
import java.util.function.Supplier

/** Создаёт сервисы воспроизведения и транскодирования, используемые графом среды выполнения. */
object RuntimePlaybackServiceFactory {
    @JvmStatic
    fun createTranscodingService(
        transcodingDao: TranscodingDao,
        settingsService: SettingsService,
        mediaFolderService: MediaFolderService,
        playerServiceSupplier: Supplier<PlayerService>,
    ): TranscodingService = TranscodingService(
        transcodingDao, settingsService, mediaFolderService, playerServiceSupplier,
    )

    @JvmStatic
    fun createPlayerService(
        playerDao: PlayerDao,
        statusService: StatusService,
        transcodingService: TranscodingService,
    ): PlayerService = PlayerService(playerDao, statusService, transcodingService)

}
