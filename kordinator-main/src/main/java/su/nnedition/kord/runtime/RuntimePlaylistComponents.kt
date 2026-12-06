package su.nnedition.kord.runtime

import su.nnedition.kord.service.CoverArtService
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.PlaylistService
import su.nnedition.kord.service.PlaylistRuntimeStorage
import su.nnedition.kord.service.SecurityService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.playlist.DefaultPlaylistExportHandler
import su.nnedition.kord.service.playlist.XspfPlaylistExportHandler

/** Creation boundary for the playlist components owned by one runtime. */
interface RuntimePlaylistComponents {
    fun createDefaultPlaylistExportHandler(playlistStorage: PlaylistRuntimeStorage): DefaultPlaylistExportHandler

    fun createXspfPlaylistExportHandler(playlistStorage: PlaylistRuntimeStorage, coverArtService: CoverArtService): XspfPlaylistExportHandler

    @Throws(Exception::class)
    fun createPlaylistService(
        securityService: SecurityService,
        settingsService: SettingsService,
        mediaFileService: MediaFileService,
        coverArtService: CoverArtService,
        playlistStorage: PlaylistRuntimeStorage,
    ): PlaylistService
}
