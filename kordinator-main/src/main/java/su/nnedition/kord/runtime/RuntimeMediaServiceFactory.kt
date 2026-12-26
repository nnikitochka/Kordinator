package su.nnedition.kord.runtime

import su.nnedition.kord.service.transcoding.TranscodingTools
import su.nnedition.kord.service.CoverArtService
import su.nnedition.kord.service.CoverArtImageService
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
import java.nio.file.Path
import javax.cache.CacheManager
import su.nnedition.kord.repository.media.AlbumRepository
import su.nnedition.kord.repository.media.ArtistRepository
import su.nnedition.kord.repository.media.MediaFileRepository
import su.nnedition.kord.repository.media.MusicFolderRepository
import su.nnedition.kord.repository.media.CoverArtRepository

/** Конструкторы компонентов графа среды выполнения для медиакаталога и разбора метаданных. */
object RuntimeMediaServiceFactory {
    @JvmStatic
    fun createMediaFolderService(
        musicFolderDao: MusicFolderRepository,
        mediaFileDao: MediaFileRepository,
        cacheManager: CacheManager,
    ): MediaFolderService = MediaFolderService(musicFolderDao, mediaFileDao, cacheManager)

    @JvmStatic
    fun createMediaFileService(
        settingsService: SettingsService,
        mediaFileDao: MediaFileRepository,
        albumDao: AlbumRepository,
        mediaFolderService: MediaFolderService,
        parser: JaudiotaggerParser,
        metaDataParserFactory: MetaDataParserFactory,
        coverArtService: CoverArtService,
        cacheManager: CacheManager,
    ): MediaFileService = MediaFileService(
        settingsService, mediaFileDao, mediaFolderService, albumDao,
        parser, metaDataParserFactory, coverArtService, cacheManager,
    )

    @JvmStatic
    fun createDefaultMetaDataParser(mediaFolderService: MediaFolderService): DefaultMetaDataParser =
        DefaultMetaDataParser(mediaFolderService)

    @JvmStatic
    fun createFFmpegParser(mediaFolderService: MediaFolderService, tools: TranscodingTools): FFmpegParser =
        FFmpegParser(mediaFolderService, tools)

    @JvmStatic
    fun createJaudiotaggerParser(mediaFolderService: MediaFolderService): JaudiotaggerParser =
        JaudiotaggerParser(mediaFolderService)

    @JvmStatic
    fun createMetaDataParserFactory(
        jaudiotaggerParser: JaudiotaggerParser,
        ffmpegParser: FFmpegParser,
        defaultMetaDataParser: DefaultMetaDataParser,
    ): MetaDataParserFactory = MetaDataParserFactory(
        arrayListOf(jaudiotaggerParser, ffmpegParser, defaultMetaDataParser),
    )

    @JvmStatic
    fun createCoverArtService(
        coverArtDao: CoverArtRepository,
        mediaFolderService: MediaFolderService,
        jaudiotaggerParser: JaudiotaggerParser,
        cacheManager: CacheManager,
    ): CoverArtService = CoverArtService(coverArtDao, mediaFolderService, jaudiotaggerParser, cacheManager)

    @JvmStatic
    fun createTagEditService(
        metaDataParserFactory: MetaDataParserFactory,
        mediaFileService: MediaFileService,
        mediaFolderService: MediaFolderService,
    ): TagEditService = TagEditService(metaDataParserFactory, mediaFileService, mediaFolderService)

    @JvmStatic
    fun createCoverArtImageService(
        mediaFileService: MediaFileService,
        coverArtService: CoverArtService,
        transcodingService: TranscodingService,
        settingsService: SettingsService,
        playlistService: PlaylistService,
        artistDao: ArtistRepository,
        albumDao: AlbumRepository,
        jaudiotaggerParser: JaudiotaggerParser,
        thumbnailRoot: Path,
    ): CoverArtImageService = CoverArtImageService(
        mediaFileService, coverArtService, transcodingService, settingsService, playlistService,
        artistDao, albumDao, jaudiotaggerParser, thumbnailRoot,
    )
}
