package su.nnedition.kord

import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import su.nnedition.kord.dao.auth.LocalAuthDao
import su.nnedition.kord.dao.user.AvatarMigrationDao
import su.nnedition.kord.dao.settings.ScrobblingSettingsDao
import su.nnedition.kord.dao.listening.ListeningDao
import su.nnedition.kord.dao.playlist.UserPlaylistDao
import su.nnedition.kord.dao.sharing.CatalogShareDao
import su.nnedition.kord.dao.playback.SavedPlayQueueDao
import su.nnedition.kord.dao.user.FavoriteDao
import su.nnedition.kord.dao.user.UserRatingDao
import su.nnedition.kord.dao.user.TrackNoteDao
import su.nnedition.kord.dao.bookmark.MediaBookmarkDao
import su.nnedition.kord.dao.library.LibraryScanDao
import su.nnedition.kord.dao.catalog.CatalogQueries
import su.nnedition.kord.service.issue.MetadataIssueService
import su.nnedition.kord.service.library.LibraryCatalogService
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.audit.JdbcAuditEventStore
import su.nnedition.kord.audit.EventJournalArchiveService
import su.nnedition.kord.dao.JdbcHelper
import su.nnedition.kord.runtime.LifecycleRegistry
import su.nnedition.kord.runtime.RuntimeCompositionRoot
import su.nnedition.kord.runtime.RuntimeConfigurationLoader
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.security.PasswordRecoveryService
import su.nnedition.kord.service.library.scan.LibraryScanService
import su.nnedition.kord.service.ArtworkSearchService
import su.nnedition.kord.service.FileArtworkManagementService
import su.nnedition.kord.service.UserPlaylistService
import su.nnedition.kord.service.SavedPlayQueueService
import su.nnedition.kord.service.VideoPlaybackSessionService
import su.nnedition.kord.service.FavoriteService
import su.nnedition.kord.service.TrackBookmarkService
import su.nnedition.kord.service.VideoBookmarkService
import su.nnedition.kord.service.TrackNoteService
import su.nnedition.kord.service.listening.ListeningService
import su.nnedition.kord.service.CatalogShareService
import su.nnedition.kord.service.UserAvatarService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.UserRatingService
import su.nnedition.kord.service.ScrobbleService
import su.nnedition.kord.service.AudioScrobblerService
import su.nnedition.kord.service.ScrobblingSettingsService
import su.nnedition.kord.service.KtorCoreMediaCatalogService
import su.nnedition.kord.dao.lyrics.LyricsMetadataDao
import su.nnedition.kord.service.lyrics.LyricsSearchService
import su.nnedition.kord.service.lyrics.TrackLyricsService
import su.nnedition.kord.dao.settings.LocalUserSettingsStore

object Kordinator {
    @JvmStatic
    fun main(args: Array<String>) {
        val configuration = RuntimeConfigurationLoader().load(args, System.getProperties(), System.getenv(), null)
        System.setProperty("kordinator.home", configuration.kordinatorHome.toString())
        val host = configuration.getProperty("kordinator.http.host", "0.0.0.0") ?: "0.0.0.0"
        val port = configuration.getIntProperty("kordinator.http.port", 8080)
        val lifecycle = LifecycleRegistry()
        Runtime.getRuntime().addShutdownHook(Thread({ lifecycle.shutdown() }, "kordinator-shutdown"))
        val runtime = RuntimeCompositionRoot(configuration, lifecycle)
        var database: KordinatorDatabase
        try {
            database = KordinatorDatabase.connect(configuration)
            lifecycle.registerShutdown("database", database)
            val legacyDataSource = runtime.createDataSource()
            runtime.migrateDatabase()
            runtime.createPersistenceGraph(legacyDataSource)
            KordinatorDatabase.migrate(database.dataSource)
        } catch (failure: Throwable) {
            lifecycle.shutdown()
            throw failure
        }
        val hotAuditEventStore = JdbcAuditEventStore(JdbcHelper(database.dataSource))
        val auditEventStore = EventJournalArchiveService(database.dataSource, hotAuditEventStore, configuration.kordinatorHome)
        lifecycle.registerShutdown("event-journal-archive", auditEventStore)
        val authService = LocalAuthService(LocalAuthDao(database.dataSource, auditEventStore))
        val libraryScanService: LibraryScanService
        if (configuration.getBooleanProperty("kordinator.create-admin", false)) {
            try {
                val console = System.console()
                    ?: throw IllegalStateException("--kordinator.create-admin requires an interactive terminal")
                val username = console.readLine("Administrator username: ").trim()
                val password = console.readPassword("Administrator password (minimum 12 characters): ")
                val confirmation = console.readPassword("Confirm administrator password: ")
                try {
                    require(password.contentEquals(confirmation)) { "Passwords do not match" }
                    authService.createInitialAdmin(username, String(password))
                    console.printf("Administrator created. Start the server without --kordinator.create-admin.%n")
                } finally {
                    password.fill('\u0000')
                    confirmation.fill('\u0000')
                }
            } finally {
                lifecycle.shutdown()
            }
            return
        }
        val legacyGraph = runtime.createPersistenceGraph(runtime.createDataSource()).daos
        val localUserSettingsStore = LocalUserSettingsStore(database.dataSource)
        val settingsService = runtime.createSettingsService(localUserSettingsStore)
        val mediaFolderService = runtime.createMediaFolderService()
        val mediaCatalogService = KtorCoreMediaCatalogService(CatalogQueries(runtime.createDataSource(), database.dataSource))
        val trackLyricsService = TrackLyricsService(
            mediaCatalogService,
            mediaFolderService,
            LyricsMetadataDao(runtime.createDataSource()),
            LyricsSearchService(runtime.createAnalyzerFactory(), runtime.createIndexManager()),
        )
        val playlistService = UserPlaylistService(UserPlaylistDao(database.dataSource), mediaCatalogService)
        val favoriteService = FavoriteService(FavoriteDao(database.dataSource), mediaCatalogService)
        val playQueueService = SavedPlayQueueService(SavedPlayQueueDao(database.dataSource), mediaCatalogService)
        val bookmarks = MediaBookmarkDao(database.dataSource)
        val bookmarkService = TrackBookmarkService(bookmarks, mediaCatalogService)
        val trackNoteService = TrackNoteService(TrackNoteDao(database.dataSource), mediaCatalogService)
        val listeningService = ListeningService(ListeningDao(database.dataSource), mediaCatalogService)
        val passwordRecoveryService = PasswordRecoveryService(authService, PasswordRecoveryService.smtp(settingsService))
        val shareService = CatalogShareService(CatalogShareDao(database.dataSource), mediaCatalogService)
        val avatarRoot = SettingsService.getKordinatorHome().resolve("avatars")
        val avatarService = UserAvatarService(avatarRoot.resolve("accounts")).also {
            it.migrateLegacyAvatars(AvatarMigrationDao(runtime.createDataSource(), database.dataSource), avatarRoot)
        }
        val healthContributors = runtime.createHealthContributorRegistry(runtime.createDataSource())
        val healthStatusAggregator = runtime.createStatusAggregator()
        val pathWatcherService = runtime.createPathWatcherService()
        val taskSchedulingService = runtime.createTaskSchedulingService()
        val databaseService = runtime.createDatabaseService(
            settingsService, legacyGraph.databaseDao, taskSchedulingService, database.dataSource,
        )
            .also { it.setEventJournalArchiveService(auditEventStore) }
        val cacheManager = runtime.createCacheManager()
        val meterRegistry = runtime.createMeterRegistry()
        val versionService = runtime.createVersionService()
        val serverInfoService = runtime.createServerInfoService(versionService, settingsService)
        val ratingService = UserRatingService(UserRatingDao(database.dataSource), mediaCatalogService)
        val coverArtService = runtime.createCoverArtService(legacyGraph.coverArtDao)
        val mediaFileService = runtime.createMediaFileService(
            settingsService,
            legacyGraph.mediaFileDao,
            legacyGraph.albumDao,
            runtime.createJaudiotaggerParser(),
            runtime.createMetaDataParserFactory(),
            coverArtService,
        )
        val artworkSearchService = ArtworkSearchService()
        val artworkManagementService = FileArtworkManagementService(mediaFileService, mediaFolderService, coverArtService)
        val tagEditService = runtime.createTagEditService(
            runtime.createMetaDataParserFactory(), mediaFileService,
        )
        val statusService = runtime.createStatusService(
            mediaFileService,
            mediaFolderService,
            settingsService,
            runtime.createTaskSchedulingService(),
        )
        val transcodingService = runtime.createTranscodingService(legacyGraph.transcodingDao, settingsService, mediaFolderService)
        val videoPlaybackService = VideoPlaybackSessionService(mediaFileService, transcodingService)
        val videoBookmarkService = VideoBookmarkService(bookmarks, mediaFileService)
        val playerService = runtime.createPlayerService(runtime.createPlayerDao(), statusService, transcodingService)
        val scrobblingSettings = ScrobblingSettingsService(ScrobblingSettingsDao(database.dataSource), SettingsService.getKordinatorHome())
        val audioScrobblerService = AudioScrobblerService(scrobblingSettings)
        val scrobbleService = ScrobbleService(
            mediaFileService,
            statusService,
            audioScrobblerService,
            scrobblingSettings,
        )
        val searchIndex = runtime.createIndexManager()
        val randomSearchService = runtime.createSearchService(mediaFileService)
        val topSongsService = runtime.createLastFmService(legacyGraph.mediaFileDao, mediaFileService, legacyGraph.artistDao)
        val captionService = runtime.createCaptionService(
            mediaFileService,
            mediaFolderService,
            settingsService,
            runtime.createMetaDataParserFactory(),
        )
        val generalSettingsService = runtime.createGeneralSettingsAdministrationService(settingsService)
        val mediaScannerService = runtime.createMediaScannerServiceWithAuditRecorder(
            settingsService,
            searchIndex,
            mediaFileService,
            mediaFolderService,
            coverArtService,
            auditEventStore,
        )
        val musicFolderAdministrationService = runtime.createMusicFolderAdministrationService(
            settingsService,
            mediaScannerService,
            mediaFolderService,
            legacyGraph.artistDao,
            legacyGraph.albumDao,
            legacyGraph.mediaFileDao,
            searchIndex,
            coverArtService,
        )
        libraryScanService = LibraryScanService(
            LibraryScanDao(database.dataSource),
            mediaFolderService,
            mediaFileService,
            mediaScannerService,
        )
        val server = embeddedServer(Netty, host = host, port = port) {
            configureApiRouting(
                authService,
                libraryScanService,
                playlistService,
                favoriteService,
                mediaFolderService,
                mediaCatalogService,
                playQueueService,
                bookmarkService,
                ratingService,
                scrobbleService,
                randomSearchService,
                settingsService.getGenreSeparators(),
                topSongsService,
                mediaFileService,
                LibraryCatalogService(legacyGraph.mediaFileDao, mediaFolderService),
                MetadataIssueService(legacyGraph.mediaFileDao, mediaFolderService),
                captionService,
                shareService,
                avatarService,
                healthContributors,
                healthStatusAggregator,
                pathWatcherService,
                taskSchedulingService,
                cacheManager,
                meterRegistry,
                statusService,
                serverInfoService,
                settingsService,
                generalSettingsService,
                transcodingService,
                musicFolderAdministrationService,
                playerService,
                databaseService,
                videoPlaybackService,
                trackNoteService,
                passwordRecoveryService,
                tagEditService,
                artworkSearchService,
                artworkManagementService,
                videoBookmarkService,
                trackLyricsService = trackLyricsService,
                listeningService = listeningService,
                auditEventRecorder = auditEventStore,
                auditEventStore = auditEventStore,
                eventJournalArchiveService = auditEventStore,
            )
        }
        lifecycle.registerShutdown("ktor-server") { server.stop(1_000, 5_000) }
        server.start(wait = true)
    }
}
