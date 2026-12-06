package su.nnedition.kord.runtime

import su.nnedition.kord.service.CoverArtService
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.PlaylistService
import su.nnedition.kord.service.PlaylistRuntimeStorage
import su.nnedition.kord.service.SecurityService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.playlist.DefaultPlaylistExportHandler
import su.nnedition.kord.service.playlist.PlaylistExportHandler
import su.nnedition.kord.service.playlist.XspfPlaylistExportHandler

/** Lazily assembles playlist components under the shared runtime lock. */
internal class RuntimePlaylistComposition(private val context: RuntimeCompositionContext) : RuntimePlaylistComponents {
    private var playlistService: PlaylistService? = null
    private var defaultPlaylistExportHandler: DefaultPlaylistExportHandler? = null
    private var xspfPlaylistExportHandler: XspfPlaylistExportHandler? = null

    override fun createDefaultPlaylistExportHandler(playlistStorage: PlaylistRuntimeStorage): DefaultPlaylistExportHandler = synchronized(context.lock) {
        if (defaultPlaylistExportHandler == null) {
            defaultPlaylistExportHandler = RuntimePlaylistServiceFactory.createDefaultExportHandler(
                    playlistStorage, context.root.createMediaFolderService())
        }
        return@synchronized defaultPlaylistExportHandler!!
    }

    override fun createXspfPlaylistExportHandler(
        playlistStorage: PlaylistRuntimeStorage,
        coverArtService: CoverArtService,
    ): XspfPlaylistExportHandler = synchronized(context.lock) {
        if (xspfPlaylistExportHandler == null) {
            xspfPlaylistExportHandler = RuntimePlaylistServiceFactory.createXspfExportHandler(
                    playlistStorage, context.root.createMediaFolderService(), coverArtService)
        }
        return@synchronized xspfPlaylistExportHandler!!
    }

    @Throws(Exception::class)
    override fun createPlaylistService(
        securityService: SecurityService,
        settingsService: SettingsService,
        mediaFileService: MediaFileService,
        coverArtService: CoverArtService,
        playlistStorage: PlaylistRuntimeStorage,
    ): PlaylistService = synchronized(context.lock) {
        if (playlistService == null) {
            val exportHandlers = listOf<PlaylistExportHandler>(
                    createDefaultPlaylistExportHandler(playlistStorage),
                    createXspfPlaylistExportHandler(playlistStorage, coverArtService))
            playlistService = RuntimePlaylistServiceFactory.createPlaylistService(
                    securityService, settingsService, exportHandlers, playlistStorage)
        }
        return@synchronized playlistService!!
    }
}
