package su.nnedition.kord.runtime

import su.nnedition.kord.service.CoverArtService
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.PathWatcherService
import su.nnedition.kord.service.PlaylistService
import su.nnedition.kord.service.PlaylistRuntimeStorage
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.VersionService
import su.nnedition.kord.repository.playback.PlayerRepository

/** Владеет графом приложения; группы компонентов используют общую блокировку и реестр жизненного цикла. */
class RuntimeCompositionRoot private constructor(
    private val context: RuntimeCompositionContext,
) : RuntimePersistenceComponents by context.persistence,
    RuntimeInfrastructureComponents by context.infrastructure,
    RuntimeSearchComponents by context.search,
    RuntimeSettingsComponents by context.settings,
    RuntimeMediaComponents by context.media,
    RuntimePlaylistComponents by context.playlist,
    RuntimePlaybackComponents by context.playback,
    RuntimeApplicationComponents by context.application {
    val configuration: RuntimeConfiguration get() = context.configuration
    val lifecycleRegistry: LifecycleRegistry get() = context.lifecycleRegistry

    init {
        context.root = this
    }

    @Throws(Exception::class)
    override fun createPathWatcherService(): PathWatcherService = context.infrastructure.createPathWatcherService()

    @Throws(Exception::class)
    override fun createPlayerDao(): PlayerRepository = context.playback.createPlayerDao()

    @Throws(java.io.IOException::class)
    override fun createVersionService(): VersionService = context.application.createVersionService()

    @Throws(Exception::class)
    override fun createPlaylistService(
        settingsService: SettingsService,
        mediaFileService: MediaFileService,
        coverArtService: CoverArtService,
        playlistStorage: PlaylistRuntimeStorage,
    ): PlaylistService = context.playlist.createPlaylistService(
        settingsService, mediaFileService, coverArtService, playlistStorage,
    )

    constructor() : this(RuntimeConfiguration(RuntimeConfiguration.DEFAULT_HEALTH_STATUS_ORDER))

    constructor(healthStatusOrder: String) : this(RuntimeConfiguration(healthStatusOrder))

    constructor(configuration: RuntimeConfiguration) : this(configuration, LifecycleRegistry())

    constructor(configuration: RuntimeConfiguration?, lifecycleRegistry: LifecycleRegistry?) : this(
        RuntimeCompositionContext(
            java.util.Objects.requireNonNull(configuration, "configuration")!!,
            java.util.Objects.requireNonNull(lifecycleRegistry, "lifecycleRegistry")!!,
        ),
    )
}
