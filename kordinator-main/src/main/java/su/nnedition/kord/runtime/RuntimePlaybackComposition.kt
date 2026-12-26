package su.nnedition.kord.runtime

import su.nnedition.kord.dao.PlayerDao
import su.nnedition.kord.dao.PlayerDaoPlayQueueFactory
import su.nnedition.kord.domain.PlayQueue
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.PlayerService
import su.nnedition.kord.service.PlayerQueueRegistry
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.StatusService
import su.nnedition.kord.service.transcoding.TranscodingService
import su.nnedition.kord.repository.playback.PlayerRepository
import su.nnedition.kord.repository.playback.TranscodingRepository
import java.nio.file.Files

/** Лениво собирает компоненты воспроизведения под общей блокировкой среды выполнения. */
internal class RuntimePlaybackComposition(private val context: RuntimeCompositionContext) : RuntimePlaybackComponents {
    private var playerDao: PlayerRepository? = null
    private var transcodingService: TranscodingService? = null
    private var playerService: PlayerService? = null
    private var playerDaoPlayQueueFactory: PlayerDaoPlayQueueFactory? = null

    @Throws(Exception::class)
    override fun createPlayerDao(): PlayerRepository = synchronized(context.lock) {
        val graph = context.persistence.requireGraph("PlayerDao")
        if (playerDao == null) {
            playerDao = PlayerDao(graph.jdbcHelper).apply { register() }
        }
        return@synchronized playerDao!!
    }

    override fun createPlayerDaoPlayQueueFactory(): PlayerDaoPlayQueueFactory = synchronized(context.lock) {
        if (playerDaoPlayQueueFactory == null) {
            val folders = context.root.createMediaFolderService()
            playerDaoPlayQueueFactory = PlayerDaoPlayQueueFactory {
                PlayQueue { file ->
                    val folder = folders.getMusicFolderById(file.folderId!!)!!
                    Files.exists(file.getFullPath(folder.path))
                }
            }
        }
        return@synchronized playerDaoPlayQueueFactory!!
    }

    override fun createTranscodingService(
        transcodingDao: TranscodingRepository,
        settingsService: SettingsService,
        mediaFolderService: MediaFolderService,
    ): TranscodingService = synchronized(context.lock) {
        return@synchronized createTranscodingService(transcodingDao, settingsService, mediaFolderService, ::requirePlayerService)
    }

    override fun createTranscodingService(
        transcodingDao: TranscodingRepository,
        settingsService: SettingsService,
        mediaFolderService: MediaFolderService,
        playerServiceSupplier: java.util.function.Supplier<PlayerService>,
    ): TranscodingService = synchronized(context.lock) {
        if (transcodingService == null) {
            transcodingService = RuntimePlaybackServiceFactory.createTranscodingService(
                    transcodingDao, settingsService, mediaFolderService, playerServiceSupplier)
        }
        return@synchronized transcodingService!!
    }

    private fun requirePlayerService(): PlayerService = synchronized(context.lock) {
        if (playerService == null) {
            throw IllegalStateException("PlayerService must be created before player transcodings are used")
        }
        return@synchronized playerService!!
    }

    override fun createPlayerService(
        playerDao: PlayerRepository,
        statusService: StatusService,
        transcodingService: TranscodingService,
    ): PlayerService = synchronized(context.lock) {
        if (playerService == null) {
            playerService = RuntimePlaybackServiceFactory.createPlayerService(
                    playerDao, statusService, transcodingService, PlayerQueueRegistry(createPlayerDaoPlayQueueFactory()),
            )
            playerService!!.init()
        }
        return@synchronized playerService!!
    }
}
