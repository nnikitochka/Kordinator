package su.nnedition.kord.runtime

import su.nnedition.kord.service.CoverArtImageService
import su.nnedition.kord.service.CoverArtService
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.PlaylistService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.TagEditService
import su.nnedition.kord.service.transcoding.TranscodingService
import su.nnedition.kord.service.metadata.DefaultMetaDataParser
import su.nnedition.kord.service.metadata.FFmpegParser
import su.nnedition.kord.service.metadata.JaudiotaggerParser
import su.nnedition.kord.service.metadata.MetaDataParserFactory
import su.nnedition.kord.repository.media.AlbumRepository
import su.nnedition.kord.repository.media.ArtistRepository
import su.nnedition.kord.repository.media.MediaFileRepository
import su.nnedition.kord.repository.media.CoverArtRepository

/** Граница создания медиакомпонентов, принадлежащих одному экземпляру среды выполнения. */
interface RuntimeMediaComponents {
    fun createMediaFolderService(): MediaFolderService

    fun createMediaFileService(
        settingsService: SettingsService,
        mediaFileDao: MediaFileRepository,
        albumDao: AlbumRepository,
        parser: JaudiotaggerParser,
        metaDataParserFactory: MetaDataParserFactory,
        coverArtService: CoverArtService,
    ): MediaFileService

    fun createDefaultMetaDataParser(): DefaultMetaDataParser

    fun createFFmpegParser(): FFmpegParser

    fun createJaudiotaggerParser(): JaudiotaggerParser

    fun createMetaDataParserFactory(): MetaDataParserFactory

    fun createCoverArtService(
        coverArtDao: CoverArtRepository,
    ): CoverArtService

    fun createTagEditService(
        metaDataParserFactory: MetaDataParserFactory,
        mediaFileService: MediaFileService,
    ): TagEditService

    fun createCoverArtImageService(
        mediaFileService: MediaFileService,
        coverArtService: CoverArtService,
        transcodingService: TranscodingService,
        settingsService: SettingsService,
        playlistService: PlaylistService,
        artistDao: ArtistRepository,
        albumDao: AlbumRepository,
    ): CoverArtImageService
}
