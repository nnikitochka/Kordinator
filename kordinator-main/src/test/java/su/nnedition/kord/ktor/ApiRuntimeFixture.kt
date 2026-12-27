package su.nnedition.kord.ktor

import su.nnedition.kord.runtime.RuntimeCompositionRoot
import su.nnedition.kord.runtime.RuntimeConfiguration
import su.nnedition.kord.runtime.RuntimeLiquibaseMigrator
import su.nnedition.kord.domain.CoverArtSource
import su.nnedition.kord.domain.MediaFile
import su.nnedition.kord.domain.MusicFolder
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.media.MediaScannerService
import su.nnedition.kord.service.media.MediaLibraryScanRun
import su.nnedition.kord.service.CoverArtService
import su.nnedition.kord.service.SettingsService
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Instant
import org.mockito.Mockito

internal class ApiRuntimeFixture(
    home: Path,
    defaultMusicFolder: Path,
    databaseName: String,
    coreDatabaseUrl: String? = null,
    historical: Boolean = false,
) : AutoCloseable {
    val runtime = RuntimeCompositionRoot(
        RuntimeConfiguration(
            mutableMapOf(
                "kordinator.home" to home.toString(),
                RuntimeConfiguration.DATABASE_URL_KEY to (coreDatabaseUrl
                    ?: "jdbc:hsqldb:mem:$databaseName;hsqldb.tx=mvcc;sql.enforce_size=false;sql.char_literal=false;sql.nulls_first=false"),
                RuntimeConfiguration.DATABASE_DRIVER_KEY to "org.hsqldb.jdbc.JDBCDriver",
                RuntimeConfiguration.DATABASE_USERNAME_KEY to "sa",
                RuntimeConfiguration.DATABASE_PASSWORD_KEY to "",
                RuntimeConfiguration.DATABASE_MIGRATION_DEFAULT_MUSIC_FOLDER_KEY to defaultMusicFolder.toString(),
                RuntimeConfiguration.DATABASE_MIGRATION_MYSQL_VARCHAR_LIMIT_KEY to "255",
            ).apply {
                if (historical) {
                    put(RuntimeConfiguration.DATABASE_MIGRATION_CHANGELOG_KEY, "classpath:liquibase/test/historical-catalog.xml")
                }
            },
        ),
    )

    fun upgradeCatalog() {
        val options = runtime.configuration.asMap() - RuntimeConfiguration.DATABASE_MIGRATION_CHANGELOG_KEY
        RuntimeLiquibaseMigrator.update(RuntimeConfiguration(options), coreDataSource)
    }

    val mediaFolderService: MediaFolderService
    val coreDataSource: javax.sql.DataSource

    init {
        runtime.createPersistenceGraph()
        coreDataSource = runtime.createDataSource()
        mediaFolderService = runtime.createMediaFolderService()
        if (mediaFolderService.getAllMusicFolders(true, true, true).isEmpty()) {
            mediaFolderService.createMusicFolder(
                MusicFolder(
                    null,
                    defaultMusicFolder,
                    "Music",
                    MusicFolder.Type.MEDIA,
                    true,
                    Instant.now(),
                ),
            )
        }
    }

    override fun close() {
        runtime.lifecycleRegistry.shutdown()
    }
}

internal fun createRealMediaServices(runtime: ApiRuntimeFixture): RealMediaServices {
    return createRealMediaServices(runtime.runtime, runtime.mediaFolderService)
}

internal fun createRealMediaServices(
    root: RuntimeCompositionRoot,
    folders: MediaFolderService = root.createMediaFolderService(),
): RealMediaServices {
    val daos = root.createPersistenceGraph().daos
    val settings = root.createSettingsService()
    val coverArt: CoverArtService = root.createCoverArtService(daos.coverArtDao)
    val mediaFiles = root.createMediaFileService(
        settings,
        daos.mediaFileDao,
        daos.albumDao,
        root.createJaudiotaggerParser(),
        root.createMetaDataParserFactory(),
        coverArt,
    )
    val index = root.createIndexManager()
    val scanner = root.createMediaScannerService(settings, index, mediaFiles, folders, coverArt)
    return RealMediaServices(mediaFiles, scanner)
}

internal fun mockCoreCatalog(
    runtime: ApiRuntimeFixture,
    folder: MusicFolder,
    relativePath: String,
    title: String,
    sizeBytes: Long,
    scanner: MediaScannerService = Mockito.mock(MediaScannerService::class.java),
    mediaFiles: MediaFileService = Mockito.mock(MediaFileService::class.java),
    artist: String? = null,
    album: String? = null,
    albumArtist: String? = null,
    genre: String? = null,
): CoreCatalogFixture {
    val folderId = requireNotNull(folder.id)
    val now = Instant.now()
    val persistedFile = MediaFile().apply {
        path = relativePath
        this.folderId = folderId
        mediaType = MediaFile.MediaType.MUSIC
        format = relativePath.substringAfterLast('.', "")
        this.title = title
        this.artist = artist
        albumName = album
        this.albumArtist = albumArtist
        this.genre = genre
        parentPath = ""
        fileSize = sizeBytes
        duration = 0.0
        created = now
        changed = now
        lastScanned = now
        childrenLastUpdated = now
        present = true
    }
    runtime.runtime.createPersistenceGraph().daos.mediaFileDao.createOrUpdateMediaFile(persistedFile) { }
    val settings = Mockito.mock(SettingsService::class.java)
    Mockito.`when`(settings.getCoverArtSource()).thenReturn(CoverArtSource.FILE_TAG)
    Mockito.`when`(settings.getCoverArtFileTypesSet()).thenReturn(setOf("cover.png", "albumart.jpg"))
    Mockito.`when`(mediaFiles.settingsService).thenReturn(settings)
    Mockito.`when`(scanner.startOrJoinScan(automatic = false)).thenAnswer {
        MediaLibraryScanRun(listOf(folder)).apply {
            trackVisited(folderId, Paths.get(relativePath))
            completion.complete(Unit)
        }
    }
    return CoreCatalogFixture(mediaFiles, scanner)
}
