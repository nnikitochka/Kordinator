package su.nnedition.kord.runtime

import su.nnedition.kord.service.CoverArtService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.PlaylistService
import su.nnedition.kord.service.PlaylistRuntimeStorage
import su.nnedition.kord.service.SecurityService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.playlist.DefaultPlaylistExportHandler
import su.nnedition.kord.service.playlist.PlaylistExportHandler
import su.nnedition.kord.service.playlist.XspfPlaylistExportHandler

/** Creates playlist import/export components and the service that composes them. */
object RuntimePlaylistServiceFactory {
    @JvmStatic
    fun createDefaultExportHandler(
        playlistStorage: PlaylistRuntimeStorage,
        mediaFolderService: MediaFolderService,
    ): DefaultPlaylistExportHandler = DefaultPlaylistExportHandler(playlistStorage, mediaFolderService)

    @JvmStatic
    fun createXspfExportHandler(
        playlistStorage: PlaylistRuntimeStorage,
        mediaFolderService: MediaFolderService,
        coverArtService: CoverArtService,
    ): XspfPlaylistExportHandler =
        XspfPlaylistExportHandler(playlistStorage, mediaFolderService, coverArtService)

    @JvmStatic
    fun createPlaylistService(
        securityService: SecurityService,
        settingsService: SettingsService,
        exportHandlers: List<PlaylistExportHandler>,
        playlistStorage: PlaylistRuntimeStorage,
    ): PlaylistService = PlaylistService(
        playlistStorage, securityService, settingsService,
        exportHandlers,
    )
}
