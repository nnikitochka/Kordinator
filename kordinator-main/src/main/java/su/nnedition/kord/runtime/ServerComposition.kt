package su.nnedition.kord.runtime

import su.nnedition.kord.api.ApiContext
import su.nnedition.kord.api.services.AccountServices
import su.nnedition.kord.api.services.AdminServices
import su.nnedition.kord.api.services.AuditServices
import su.nnedition.kord.api.services.CatalogServices
import su.nnedition.kord.api.services.LibraryServices
import su.nnedition.kord.api.services.MonitoringServices
import su.nnedition.kord.api.services.PlaybackServices
import su.nnedition.kord.api.services.UserMediaServices
import su.nnedition.kord.audit.EventJournalArchiveService
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.security.PasswordRecoveryService
import su.nnedition.kord.service.ArtworkSearchService
import su.nnedition.kord.service.AudioScrobblerService
import su.nnedition.kord.service.CatalogShareService
import su.nnedition.kord.service.FavoriteService
import su.nnedition.kord.service.FileArtworkManagementService
import su.nnedition.kord.service.KtorCoreMediaCatalogService
import su.nnedition.kord.service.SavedPlayQueueService
import su.nnedition.kord.service.ScrobbleService
import su.nnedition.kord.service.ScrobblingSettingsService
import su.nnedition.kord.service.TrackBookmarkService
import su.nnedition.kord.service.TrackNoteService
import su.nnedition.kord.service.UserAvatarService
import su.nnedition.kord.service.UserPlaylistService
import su.nnedition.kord.service.UserRatingService
import su.nnedition.kord.service.VideoBookmarkService
import su.nnedition.kord.service.VideoPlaybackSessionService
import su.nnedition.kord.service.issue.MetadataIssueService
import su.nnedition.kord.service.library.LibraryCatalogService
import su.nnedition.kord.service.library.scan.LibraryScanService
import su.nnedition.kord.service.listening.ListeningService
import su.nnedition.kord.service.lyrics.LyricsSearchService
import su.nnedition.kord.service.lyrics.TrackLyricsService
import su.nnedition.kord.service.media.MediaScannerService

/** The administrator command uses the same account database without starting media services. */
internal class ServerComposition(runtime: RuntimeCompositionRoot) {
    private val persistence = runtime.createServerPersistence()
    private val journal = EventJournalArchiveService(persistence.audit, runtime.configuration.kordinatorHome).also {
        runtime.lifecycleRegistry.registerShutdown("event-journal-archive", it)
    }
    val auth = LocalAuthService(persistence.auth)
    val api: ApiContext by lazy { ServerApiFactory(runtime, persistence, auth, journal).create() }
}

/** Share one set of media, scheduling and audit services across all route groups. */
private class ServerApiFactory(
    private val runtime: RuntimeCompositionRoot,
    private val persistence: ServerPersistence,
    private val auth: LocalAuthService,
    private val journal: EventJournalArchiveService,
) {
    private val media = persistence.media
    private val settings = runtime.createSettingsService()
    private val folders = runtime.createMediaFolderService()
    private val catalog = KtorCoreMediaCatalogService(persistence.catalogQueries)
    private val index = runtime.createIndexManager()
    private val accounts = createAccounts()
    private val watcher = runtime.createPathWatcherService()
    private val scheduler = runtime.createTaskSchedulingService()
    private val database = runtime.createDatabaseService(settings, persistence.database, scheduler).also {
        it.setEventJournalArchiveService(journal)
    }
    private val artwork = runtime.createCoverArtService(media.coverArtDao)
    private val parsers = runtime.createMetaDataParserFactory()
    private val files = runtime.createMediaFileService(
        settings, media.mediaFileDao, media.albumDao, runtime.createJaudiotaggerParser(), parsers, artwork,
    )
    private val status = runtime.createStatusService(files, folders, settings, scheduler)

    fun create(): ApiContext {
        val playback = createPlayback()
        val catalogServices = createCatalog()
        val scanner = runtime.createMediaScannerServiceWithAuditRecorder(settings, index, files, folders, artwork, journal)
        return ApiContext(
            accounts = accounts,
            library = createLibrary(scanner),
            catalog = catalogServices,
            collection = createCollection(),
            playback = playback,
            admin = createAdmin(scanner),
            monitoring = createMonitoring(),
            audit = AuditServices(archives = journal),
        )
    }

    private fun createAccounts(): AccountServices {
        val root = runtime.configuration.kordinatorHome.resolve("avatars")
        val avatars = UserAvatarService(root.resolve("accounts"))
        avatars.migrateLegacyAvatars(persistence.avatarMigration, root)
        return AccountServices(
            auth = auth,
            passwordRecovery = PasswordRecoveryService(auth, PasswordRecoveryService.smtp(settings)),
            avatars = avatars,
        )
    }

    private fun createLibrary(scanner: MediaScannerService) = LibraryServices(
        folders = folders,
        files = files,
        scans = LibraryScanService(persistence.scans, folders, files, scanner),
        catalog = LibraryCatalogService(media.mediaFileDao, folders),
        metadataIssues = MetadataIssueService(media.mediaFileDao, folders),
        tags = runtime.createTagEditService(parsers, files),
    )

    private fun createCatalog() = CatalogServices(
        media = catalog,
        search = runtime.createSearchService(files),
        genreSeparators = settings.getGenreSeparators(),
        topSongs = runtime.createLastFmService(media.mediaFileDao, files, media.artistDao),
        lyrics = TrackLyricsService(
            catalog, folders, media.lyricsMetadataDao, LyricsSearchService(runtime.createAnalyzerFactory(), index),
        ),
        artworkSearch = ArtworkSearchService(),
        artworkManagement = FileArtworkManagementService(files, folders, artwork),
    )

    private fun createCollection() = UserMediaServices(
        playlists = UserPlaylistService(persistence.playlists, catalog),
        favorites = FavoriteService(persistence.favorites, catalog),
        ratings = UserRatingService(persistence.ratings, catalog),
        notes = TrackNoteService(persistence.notes, catalog),
        shares = CatalogShareService(persistence.shares, catalog),
    )

    private fun createPlayback(): PlaybackServices {
        val transcoding = runtime.createTranscodingService(media.transcodingDao, settings, folders)
        val scrobbling = ScrobblingSettingsService(persistence.scrobbling, runtime.configuration.kordinatorHome)
        return PlaybackServices(
            queue = SavedPlayQueueService(persistence.savedQueue, catalog),
            bookmarks = TrackBookmarkService(persistence.bookmarks, catalog),
            videoBookmarks = VideoBookmarkService(persistence.bookmarks, files),
            video = VideoPlaybackSessionService(files, transcoding),
            captions = runtime.createCaptionService(files, folders, settings, parsers),
            listening = ListeningService(persistence.listening, catalog),
            scrobbling = ScrobbleService(files, status, AudioScrobblerService(scrobbling), scrobbling),
            transcoding = transcoding,
            players = runtime.createPlayerService(runtime.createPlayerDao(), status, transcoding),
        )
    }

    private fun createAdmin(scanner: MediaScannerService) = AdminServices(
        settings = settings,
        generalSettings = runtime.createGeneralSettingsAdministrationService(settings),
        musicFolders = runtime.createMusicFolderAdministrationService(
            settings, scanner, folders, media.artistDao, media.albumDao, media.mediaFileDao, index, artwork,
        ),
        database = database,
        pathWatcher = watcher,
        scheduler = scheduler,
    )

    private fun createMonitoring() = MonitoringServices(
        healthContributors = runtime.createHealthContributorRegistry(persistence.healthIndicator),
        healthStatusAggregator = runtime.createStatusAggregator(),
        cache = runtime.createCacheManager(),
        metrics = runtime.createMeterRegistry(),
        status = status,
        serverInfo = runtime.createServerInfoService(runtime.createVersionService(), settings),
    )
}
