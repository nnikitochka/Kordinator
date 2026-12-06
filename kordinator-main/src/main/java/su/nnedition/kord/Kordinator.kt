package su.nnedition.kord

import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.runtime.LifecycleRegistry
import su.nnedition.kord.runtime.RuntimeCompositionRoot
import su.nnedition.kord.runtime.RuntimeConfigurationLoader
import su.nnedition.kord.runtime.KordinatorDatabase
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.security.PasswordRecoveryService
import su.nnedition.kord.security.LegacyCredentialEncoderRegistry
import su.nnedition.kord.service.library.scan.LibraryScanService
import su.nnedition.kord.service.ArtworkSearchService
import su.nnedition.kord.service.FileArtworkManagementService
import su.nnedition.kord.service.UserPlaylistService
import su.nnedition.kord.service.PlaylistRuntimeStorage
import su.nnedition.kord.service.SavedPlayQueueService
import su.nnedition.kord.service.VideoPlaybackSessionService
import su.nnedition.kord.service.jukebox.JukeboxService
import su.nnedition.kord.service.FavoriteService
import su.nnedition.kord.service.TrackBookmarkService
import su.nnedition.kord.service.VideoBookmarkService
import su.nnedition.kord.service.TrackNoteService
import su.nnedition.kord.service.ListeningService
import su.nnedition.kord.service.CatalogShareService
import su.nnedition.kord.service.UserAvatarService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.UserRatingService
import su.nnedition.kord.service.ScrobbleService
import su.nnedition.kord.service.KtorCoreMediaCatalogService
import su.nnedition.kord.service.lyrics.LyricsMetadataDao
import su.nnedition.kord.service.lyrics.LyricsSearchService
import su.nnedition.kord.service.lyrics.TrackLyricsService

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
        val authService = LocalAuthService(database.dataSource)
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
        val settingsService = runtime.createSettingsService()
        val mediaFolderService = runtime.createMediaFolderService()
        val mediaCatalogService = KtorCoreMediaCatalogService(runtime.createDataSource(), database.dataSource)
        val trackLyricsService = TrackLyricsService(
            mediaCatalogService,
            mediaFolderService,
            LyricsMetadataDao(runtime.createDataSource()),
            LyricsSearchService(runtime.createAnalyzerFactory(), runtime.createIndexManager()),
        )
        val playlistService = UserPlaylistService(database.dataSource, mediaCatalogService)
        val playlistStorage = PlaylistRuntimeStorage(playlistService, legacyGraph.mediaFileDao)
        val favoriteService = FavoriteService(database.dataSource, mediaCatalogService)
        val playQueueService = SavedPlayQueueService(database.dataSource, mediaCatalogService)
        val bookmarkService = TrackBookmarkService(database.dataSource, mediaCatalogService)
        val trackNoteService = TrackNoteService(database.dataSource, mediaCatalogService)
        val listeningService = ListeningService(database.dataSource, mediaCatalogService)
        val passwordRecoveryService = PasswordRecoveryService(authService, PasswordRecoveryService.smtp(settingsService))
        val shareService = CatalogShareService(database.dataSource, mediaCatalogService)
        val avatarRoot = SettingsService.getKordinatorHome().resolve("avatars")
        val avatarService = UserAvatarService(avatarRoot.resolve("accounts")).also {
            it.migrateLegacyAvatars(runtime.createDataSource(), database.dataSource, avatarRoot)
        }
        val healthContributors = runtime.createHealthContributorRegistry(runtime.createDataSource())
        val healthStatusAggregator = runtime.createStatusAggregator()
        val pathWatcherService = runtime.createPathWatcherService()
        val taskSchedulingService = runtime.createTaskSchedulingService()
        val databaseService = runtime.createDatabaseService(settingsService, legacyGraph.databaseDao, taskSchedulingService)
        val cacheManager = runtime.createCacheManager()
        val meterRegistry = runtime.createMeterRegistry()
        val versionService = runtime.createVersionService()
        val serverInfoService = runtime.createServerInfoService(versionService, settingsService)
        val ratingService = UserRatingService(database.dataSource, mediaCatalogService)
        val securityService = runtime.createSecurityService(
            legacyGraph.userDao,
            settingsService,
            mediaFolderService,
            LegacyCredentialEncoderRegistry(settingsService),
        )
        val coverArtService = runtime.createCoverArtService(legacyGraph.coverArtDao)
        val mediaFileService = runtime.createMediaFileService(
            securityService,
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
            runtime.createMetaDataParserFactory(), mediaFileService, securityService,
        )
        val statusService = runtime.createStatusService(
            mediaFileService,
            mediaFolderService,
            settingsService,
            runtime.createTaskSchedulingService(),
        )
        val transcodingService = runtime.createTranscodingService(legacyGraph.transcodingDao, settingsService, mediaFolderService)
        val videoPlaybackService = VideoPlaybackSessionService(mediaFileService, transcodingService)
        val videoBookmarkService = VideoBookmarkService(database.dataSource, mediaFileService)
        val playerService = runtime.createPlayerService(runtime.createPlayerDao(), statusService, securityService, transcodingService)
        val audioScrobblerService = runtime.createAudioScrobblerService(settingsService, securityService)
        val scrobbleService = ScrobbleService(
            mediaFileService,
            statusService,
            audioScrobblerService,
        )
        val lyricsService = runtime.createLyricsService()
        val searchIndex = runtime.createIndexManager()
        val randomSearchService = runtime.createSearchService(mediaFileService)
        val topSongsService = runtime.createLastFmService(legacyGraph.mediaFileDao, mediaFileService, legacyGraph.artistDao)
        val captionService = runtime.createCaptionService(
            mediaFileService,
            mediaFolderService,
            settingsService,
            runtime.createMetaDataParserFactory(),
        )
        val corePlaylistService = runtime.createPlaylistService(securityService, settingsService, mediaFileService, coverArtService, playlistStorage)
        corePlaylistService.importPlaylists()
        val legacyJukeboxEngine = runtime.createJukeboxLegacySubsonicService(
            transcodingService,
            audioScrobblerService,
            statusService,
            settingsService,
            securityService,
            mediaFileService,
        )
        val legacyJukeboxService = runtime.createJukeboxService(legacyJukeboxEngine)
        val jukeboxService = JukeboxService(mediaFolderService, legacyJukeboxEngine)
        val upnpContentDirectory = runtime.createFolderBasedContentDirectory(
            mediaFileService,
            mediaFolderService,
            corePlaylistService,
            searchIndex,
            settingsService,
            playerService,
            transcodingService,
            runtime.createJwtSecurityService(settingsService),
        )
        val upnpService = runtime.createUpnpService(settingsService, upnpContentDirectory)
        val generalSettingsService = runtime.createGeneralSettingsAdministrationService(settingsService, corePlaylistService)
        val mediaScannerService = runtime.createMediaScannerService(
            corePlaylistService,
            settingsService,
            searchIndex,
            mediaFileService,
            mediaFolderService,
            coverArtService,
        )
        val musicFolderAdministrationService = runtime.createMusicFolderAdministrationService(
            settingsService,
            mediaScannerService,
            mediaFolderService,
            legacyGraph.artistDao,
            legacyGraph.albumDao,
            legacyGraph.mediaFileDao,
            searchIndex,
            corePlaylistService,
            coverArtService,
        )
        libraryScanService = LibraryScanService(
            database.dataSource,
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
                lyricsService,
                randomSearchService,
                settingsService.getGenreSeparators(),
                topSongsService,
                mediaFileService,
                legacyGraph.artistDao,
                legacyGraph.mediaFileDao,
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
                securityService,
                serverInfoService,
                settingsService,
                generalSettingsService,
                transcodingService,
                upnpService,
                musicFolderAdministrationService,
                playerService,
                legacyJukeboxService,
                databaseService,
                videoPlaybackService,
                jukeboxService,
                trackNoteService,
                passwordRecoveryService,
                tagEditService,
                artworkSearchService,
                artworkManagementService,
                videoBookmarkService,
                trackLyricsService = trackLyricsService,
                onInitialAdminCreated = { corePlaylistService.importPlaylists() },
                listeningService = listeningService,
            )
        }
        lifecycle.registerShutdown("ktor-server") { server.stop(1_000, 5_000) }
        server.start(wait = true)
    }
}
