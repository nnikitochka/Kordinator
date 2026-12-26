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

/** Лениво собирает медиакомпоненты под общей блокировкой среды выполнения. */
internal class RuntimeMediaComposition(private val context: RuntimeCompositionContext) : RuntimeMediaComponents {
    private var mediaFolderService: MediaFolderService? = null
    private var mediaFileService: MediaFileService? = null
    private var defaultMetaDataParser: DefaultMetaDataParser? = null
    private var ffmpegParser: FFmpegParser? = null
    private var jaudiotaggerParser: JaudiotaggerParser? = null
    private var metaDataParserFactory: MetaDataParserFactory? = null
    private var coverArtService: CoverArtService? = null
    private var tagEditService: TagEditService? = null
    private var coverArtImageService: CoverArtImageService? = null

    override fun createMediaFolderService(): MediaFolderService = synchronized(context.lock) {
        val daos = context.persistence.requireGraph("media services").daos
        if (mediaFolderService == null) {
            mediaFolderService = RuntimeMediaServiceFactory.createMediaFolderService(
                    daos.musicFolderDao,
                    daos.mediaFileDao, context.root.createCacheManager())
        }
        return@synchronized mediaFolderService!!
    }

    override fun createMediaFileService(
        settingsService: SettingsService,
        mediaFileDao: MediaFileRepository,
        albumDao: AlbumRepository,
        parser: JaudiotaggerParser,
        metaDataParserFactory: MetaDataParserFactory,
        coverArtService: CoverArtService,
    ): MediaFileService = synchronized(context.lock) {
        if (mediaFileService == null) {
            mediaFileService = RuntimeMediaServiceFactory.createMediaFileService(
                    settingsService, mediaFileDao, albumDao, createMediaFolderService(),
                    parser, metaDataParserFactory, coverArtService, context.root.createCacheManager())
        }
        return@synchronized mediaFileService!!
    }

    override fun createDefaultMetaDataParser(): DefaultMetaDataParser = synchronized(context.lock) {
        if (defaultMetaDataParser == null) {
            defaultMetaDataParser = RuntimeMediaServiceFactory.createDefaultMetaDataParser(createMediaFolderService())
        }
        return@synchronized defaultMetaDataParser!!
    }

    override fun createFFmpegParser(): FFmpegParser = synchronized(context.lock) {
        if (ffmpegParser == null) {
            ffmpegParser = RuntimeMediaServiceFactory.createFFmpegParser(createMediaFolderService(), context.transcodingTools)
        }
        return@synchronized ffmpegParser!!
    }

    override fun createJaudiotaggerParser(): JaudiotaggerParser = synchronized(context.lock) {
        if (jaudiotaggerParser == null) {
            jaudiotaggerParser = RuntimeMediaServiceFactory.createJaudiotaggerParser(createMediaFolderService())
        }
        return@synchronized jaudiotaggerParser!!
    }

    override fun createMetaDataParserFactory(): MetaDataParserFactory = synchronized(context.lock) {
        if (metaDataParserFactory == null) {
            metaDataParserFactory = RuntimeMediaServiceFactory.createMetaDataParserFactory(
                    createJaudiotaggerParser(), createFFmpegParser(), createDefaultMetaDataParser())
        }
        return@synchronized metaDataParserFactory!!
    }

    override fun createCoverArtService(
        coverArtDao: CoverArtRepository,
    ): CoverArtService = synchronized(context.lock) {
        if (coverArtService == null) {
            coverArtService = RuntimeMediaServiceFactory.createCoverArtService(
                    coverArtDao, createMediaFolderService(), createJaudiotaggerParser(), context.root.createCacheManager())
        }
        return@synchronized coverArtService!!
    }

    override fun createTagEditService(
        metaDataParserFactory: MetaDataParserFactory,
        mediaFileService: MediaFileService,
    ): TagEditService = synchronized(context.lock) {
        if (tagEditService == null) {
            tagEditService = RuntimeMediaServiceFactory.createTagEditService(
                    metaDataParserFactory, mediaFileService, createMediaFolderService())
        }
        return@synchronized tagEditService!!
    }

    override fun createCoverArtImageService(
        mediaFileService: MediaFileService,
        coverArtService: CoverArtService,
        transcodingService: TranscodingService,
        settingsService: SettingsService,
        playlistService: PlaylistService,
        artistDao: ArtistRepository,
        albumDao: AlbumRepository,
    ): CoverArtImageService = synchronized(context.lock) {
        if (coverArtImageService == null) {
            coverArtImageService = RuntimeMediaServiceFactory.createCoverArtImageService(
                mediaFileService, coverArtService, transcodingService, settingsService, playlistService,
                artistDao, albumDao, createJaudiotaggerParser(), context.configuration.kordinatorHome.resolve("thumbs"),
            )
            coverArtImageService!!.init()
        }
        return@synchronized coverArtImageService!!
    }
}
