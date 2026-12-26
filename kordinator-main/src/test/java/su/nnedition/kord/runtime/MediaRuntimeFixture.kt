package su.nnedition.kord.runtime

/** Создаёт медиа-сервисы, используемые в тестах сканирования и поиска. */
class MediaRuntimeFixture(database: RuntimeDatabaseRule) {
    private val runtime = database.runtime
    val daos: DaoGraph = database.persistence.daos
    private val settings = runtime.createSettingsService()
    val mediaFolders = runtime.createMediaFolderService()
    private val coverArt = runtime.createCoverArtService(daos.coverArtDao)
    val mediaFiles = runtime.createMediaFileService(
        settings,
        daos.mediaFileDao,
        daos.albumDao,
        runtime.createJaudiotaggerParser(),
        runtime.createMetaDataParserFactory(),
        coverArt,
    )
    val index = runtime.createIndexManager()
    val scanner = runtime.createMediaScannerService(settings, index, mediaFiles, mediaFolders, coverArt)
    val search = runtime.createSearchService(mediaFiles)
}
