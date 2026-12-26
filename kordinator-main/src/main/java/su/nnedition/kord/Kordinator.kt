package su.nnedition.kord

import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import su.nnedition.kord.service.issue.MetadataIssueService
import su.nnedition.kord.service.library.LibraryCatalogService
import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.configureApiRouting
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AdminServices
import su.nnedition.kord.api.services.AuditServices
import su.nnedition.kord.api.services.CatalogServices
import su.nnedition.kord.api.services.LibraryServices
import su.nnedition.kord.api.services.MonitoringServices
import su.nnedition.kord.api.services.PlaybackServices
import su.nnedition.kord.api.services.UserMediaServices
import su.nnedition.kord.audit.EventJournalArchiveService
import su.nnedition.kord.runtime.LifecycleRegistry
import su.nnedition.kord.runtime.RuntimeCompositionRoot
import su.nnedition.kord.runtime.RuntimeConfigurationLoader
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
        val persistence = try {
            runtime.createServerPersistence()
        } catch (failure: Throwable) {
            lifecycle.shutdown()
            throw failure
        }
        val auditEventStore = EventJournalArchiveService(persistence.audit, configuration.kordinatorHome)
        lifecycle.registerShutdown("event-journal-archive", auditEventStore)
        val authService = LocalAuthService(persistence.auth)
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
        val media = persistence.media
        val settingsService = runtime.createSettingsService()
        val mediaFolderService = runtime.createMediaFolderService()
        val mediaCatalogService = KtorCoreMediaCatalogService(persistence.catalogQueries)
        val trackLyricsService = TrackLyricsService(
            mediaCatalogService,
            mediaFolderService,
            media.lyricsMetadataDao,
            LyricsSearchService(runtime.createAnalyzerFactory(), runtime.createIndexManager()),
        )
        val playlistService = UserPlaylistService(persistence.playlists, mediaCatalogService)
        val favoriteService = FavoriteService(persistence.favorites, mediaCatalogService)
        val playQueueService = SavedPlayQueueService(persistence.savedQueue, mediaCatalogService)
        val bookmarkService = TrackBookmarkService(persistence.bookmarks, mediaCatalogService)
        val trackNoteService = TrackNoteService(persistence.notes, mediaCatalogService)
        val listeningService = ListeningService(persistence.listening, mediaCatalogService)
        val passwordRecoveryService = PasswordRecoveryService(authService, PasswordRecoveryService.smtp(settingsService))
        val shareService = CatalogShareService(persistence.shares, mediaCatalogService)
        val avatarRoot = SettingsService.getKordinatorHome().resolve("avatars")
        val avatarService = UserAvatarService(avatarRoot.resolve("accounts")).also {
            it.migrateLegacyAvatars(persistence.avatarMigration, avatarRoot)
        }
        val healthContributors = runtime.createHealthContributorRegistry(persistence.healthIndicator)
        val healthStatusAggregator = runtime.createStatusAggregator()
        val pathWatcherService = runtime.createPathWatcherService()
        val taskSchedulingService = runtime.createTaskSchedulingService()
        val databaseService = runtime.createDatabaseService(
            settingsService, persistence.database, taskSchedulingService,
        )
            .also { it.setEventJournalArchiveService(auditEventStore) }
        val cacheManager = runtime.createCacheManager()
        val meterRegistry = runtime.createMeterRegistry()
        val versionService = runtime.createVersionService()
        val serverInfoService = runtime.createServerInfoService(versionService, settingsService)
        val ratingService = UserRatingService(persistence.ratings, mediaCatalogService)
        val coverArtService = runtime.createCoverArtService(media.coverArtDao)
        val mediaFileService = runtime.createMediaFileService(
            settingsService,
            media.mediaFileDao,
            media.albumDao,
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
            taskSchedulingService,
        )
        val transcodingService = runtime.createTranscodingService(media.transcodingDao, settingsService, mediaFolderService)
        val videoPlaybackService = VideoPlaybackSessionService(mediaFileService, transcodingService)
        val videoBookmarkService = VideoBookmarkService(persistence.bookmarks, mediaFileService)
        val playerService = runtime.createPlayerService(runtime.createPlayerDao(), statusService, transcodingService)
        val scrobblingSettings = ScrobblingSettingsService(persistence.scrobbling, SettingsService.getKordinatorHome())
        val audioScrobblerService = AudioScrobblerService(scrobblingSettings)
        val scrobbleService = ScrobbleService(
            mediaFileService,
            statusService,
            audioScrobblerService,
            scrobblingSettings,
        )
        val searchIndex = runtime.createIndexManager()
        val randomSearchService = runtime.createSearchService(mediaFileService)
        val topSongsService = runtime.createLastFmService(media.mediaFileDao, mediaFileService, media.artistDao)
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
            media.artistDao,
            media.albumDao,
            media.mediaFileDao,
            searchIndex,
            coverArtService,
        )
        val libraryScanService = LibraryScanService(
            persistence.scans,
            mediaFolderService,
            mediaFileService,
            mediaScannerService,
        )
        val server = embeddedServer(Netty, host = host, port = port) {
            val api = ApiContext(
                accounts = AccountServices(
                    auth = authService,
                    passwordRecovery = passwordRecoveryService,
                    avatars = avatarService,
                ),
                library = LibraryServices(
                    folders = mediaFolderService,
                    files = mediaFileService,
                    scans = libraryScanService,
                    catalog = LibraryCatalogService(media.mediaFileDao, mediaFolderService),
                    metadataIssues = MetadataIssueService(media.mediaFileDao, mediaFolderService),
                    tags = tagEditService,
                ),
                catalog = CatalogServices(
                    media = mediaCatalogService,
                    search = randomSearchService,
                    genreSeparators = settingsService.getGenreSeparators(),
                    topSongs = topSongsService,
                    lyrics = trackLyricsService,
                    artworkSearch = artworkSearchService,
                    artworkManagement = artworkManagementService,
                ),
                collection = UserMediaServices(
                    playlists = playlistService,
                    favorites = favoriteService,
                    ratings = ratingService,
                    notes = trackNoteService,
                    shares = shareService,
                ),
                playback = PlaybackServices(
                    queue = playQueueService,
                    bookmarks = bookmarkService,
                    videoBookmarks = videoBookmarkService,
                    video = videoPlaybackService,
                    captions = captionService,
                    listening = listeningService,
                    scrobbling = scrobbleService,
                    transcoding = transcodingService,
                    players = playerService,
                ),
                admin = AdminServices(
                    settings = settingsService,
                    generalSettings = generalSettingsService,
                    musicFolders = musicFolderAdministrationService,
                    database = databaseService,
                    pathWatcher = pathWatcherService,
                    scheduler = taskSchedulingService,
                ),
                monitoring = MonitoringServices(
                    healthContributors = healthContributors,
                    healthStatusAggregator = healthStatusAggregator,
                    cache = cacheManager,
                    metrics = meterRegistry,
                    status = statusService,
                    serverInfo = serverInfoService,
                ),
                audit = AuditServices(archives = auditEventStore),
            )
            configureApiRouting(api)
        }
        lifecycle.registerShutdown("ktor-server") { server.stop(1_000, 5_000) }
        server.start(wait = true)
    }
}
