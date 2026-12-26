package su.nnedition.kord.runtime

import su.nnedition.kord.service.CoverArtService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.PlaylistService
import su.nnedition.kord.service.PlaylistRuntimeStorage
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.playlist.DefaultPlaylistExportHandler
import su.nnedition.kord.service.playlist.PlaylistExportHandler
import su.nnedition.kord.service.playlist.XspfPlaylistExportHandler

/** Создаёт компоненты импорта и экспорта плейлистов и объединяющий их сервис. */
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
        settingsService: SettingsService,
        exportHandlers: List<PlaylistExportHandler>,
        playlistStorage: PlaylistRuntimeStorage,
    ): PlaylistService = PlaylistService(
        playlistStorage, settingsService,
        exportHandlers,
    )
}
