package su.nnedition.kord.api

import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import su.nnedition.kord.serialization.KordinatorJson

import io.ktor.server.application.Application
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.bearer
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.micrometer.core.instrument.MeterRegistry
import javax.cache.CacheManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import su.nnedition.kord.service.issue.MetadataIssueService
import su.nnedition.kord.service.library.LibraryCatalogService
import su.nnedition.kord.audit.AuditEventRecorder
import su.nnedition.kord.audit.AuditEventStore
import su.nnedition.kord.audit.EventJournalArchiveService
import su.nnedition.kord.health.HealthContributorRegistry
import su.nnedition.kord.health.StatusAggregator
import su.nnedition.kord.security.LocalAuthService
import su.nnedition.kord.security.LoginRateLimiter
import su.nnedition.kord.security.PasswordRecoveryService
import su.nnedition.kord.service.ArtworkManagementService
import su.nnedition.kord.service.CaptionService
import su.nnedition.kord.service.DatabaseService
import su.nnedition.kord.service.GeneralSettingsAdministrationService
import su.nnedition.kord.service.KtorCoreMediaCatalogService
import su.nnedition.kord.service.lastfm.LastFmService
import su.nnedition.kord.service.lyrics.TrackLyricsService
import su.nnedition.kord.service.media.MediaFileService
import su.nnedition.kord.service.media.MediaFolderService
import su.nnedition.kord.service.MusicFolderAdministrationService
import su.nnedition.kord.service.PathWatcherService
import su.nnedition.kord.service.PlayerService
import su.nnedition.kord.service.SearchService
import su.nnedition.kord.service.ServerInfoService
import su.nnedition.kord.service.SettingsService
import su.nnedition.kord.service.ArtworkSearchService
import su.nnedition.kord.service.AudioTranscodingService
import su.nnedition.kord.service.UserAvatarService
import su.nnedition.kord.service.TrackBookmarkService
import su.nnedition.kord.service.FavoriteService
import su.nnedition.kord.service.library.scan.LibraryScanService
import su.nnedition.kord.service.SavedPlayQueueService
import su.nnedition.kord.service.UserPlaylistService
import su.nnedition.kord.service.UserRatingService
import su.nnedition.kord.service.ScrobbleService
import su.nnedition.kord.service.CatalogShareService
import su.nnedition.kord.service.TrackNoteService
import su.nnedition.kord.service.listening.ListeningService
import su.nnedition.kord.service.VideoBookmarkService
import su.nnedition.kord.service.VideoPlaybackSessionService
import su.nnedition.kord.service.StatusService
import su.nnedition.kord.service.TagEditService
import su.nnedition.kord.service.TaskSchedulingService
import su.nnedition.kord.service.transcoding.TranscodingService
import su.nnedition.kord.api.module.admin.library.adminLibraryRoutes
import su.nnedition.kord.api.module.admin.audit.adminEventJournalRoutes
import su.nnedition.kord.api.module.admin.library.libraryScanRoutes
import su.nnedition.kord.api.module.admin.player.adminPlayerRoutes
import su.nnedition.kord.api.module.admin.database.databaseRoutes
import su.nnedition.kord.api.module.admin.settings.adminSettingsRoutes
import su.nnedition.kord.api.module.admin.status.adminStatusRoutes
import su.nnedition.kord.api.module.admin.user.adminUserLibrariesRoutes
import su.nnedition.kord.api.module.admin.user.adminUserManagementRoutes
import su.nnedition.kord.api.module.admin.user.adminUserRoutes
import su.nnedition.kord.api.module.album.albumRoutes
import su.nnedition.kord.api.module.artist.artistRoutes
import su.nnedition.kord.api.module.artwork.artworkRoutes
import su.nnedition.kord.api.module.auth.authRoutes
import su.nnedition.kord.api.module.catalog.catalogRoutes
import su.nnedition.kord.api.module.favorite.favoriteRoutes
import su.nnedition.kord.api.module.media.mediaRoutes
import su.nnedition.kord.api.module.metadata.metadataRoutes
import su.nnedition.kord.api.module.playlist.playlistRoutes
import su.nnedition.kord.api.module.public.publicRoutes
import su.nnedition.kord.api.module.search.searchRoutes
import su.nnedition.kord.api.module.share.shareRoutes
import su.nnedition.kord.api.module.track.trackRoutes
import su.nnedition.kord.api.module.track.lyric.trackLyricsRoutes
import su.nnedition.kord.api.module.user.playback.userPlaybackRoutes
import su.nnedition.kord.api.module.user.profile.userProfileRoutes

internal val authDispatcher = Dispatchers.IO.limitedParallelism(4)
internal val scanDispatcher = Dispatchers.IO.limitedParallelism(2)
internal const val MAX_AVATAR_BYTES = 5 * 1024 * 1024
internal const val MAX_DATABASE_IMPORT_BYTES = 256L * 1024 * 1024
internal const val MAX_DATABASE_IMPORT_EXPANDED_BYTES = 1024L * 1024 * 1024

/** Installs Ktor plugins and registers the HTTP routes for the configured services. */
fun Application.configureApiRouting(
    authService: LocalAuthService? = null,
    libraryScanService: LibraryScanService? = null,
    playlistService: UserPlaylistService? = null,
    favoriteService: FavoriteService? = null,
    mediaFolderService: MediaFolderService? = null,
    mediaCatalogService: KtorCoreMediaCatalogService? = null,
    playQueueService: SavedPlayQueueService? = null,
    bookmarkService: TrackBookmarkService? = null,
    ratingService: UserRatingService? = null,
    scrobbleService: ScrobbleService? = null,
    randomSearchService: SearchService? = null,
    genreSeparators: String = ";",
    topSongsService: LastFmService? = null,
    mediaFileService: MediaFileService? = null,
    libraryCatalog: LibraryCatalogService? = null,
    metadataIssueService: MetadataIssueService? = null,
    captionService: CaptionService? = null,
    shareService: CatalogShareService? = null,
    avatarService: UserAvatarService? = null,
    healthContributors: HealthContributorRegistry? = null,
    healthStatusAggregator: StatusAggregator? = null,
    pathWatcherService: PathWatcherService? = null,
    taskSchedulingService: TaskSchedulingService? = null,
    cacheManager: CacheManager? = null,
    meterRegistry: MeterRegistry? = null,
    statusService: StatusService? = null,
    serverInfoService: ServerInfoService? = null,
    settingsService: SettingsService? = null,
    generalSettingsService: GeneralSettingsAdministrationService? = null,
    transcodingService: TranscodingService? = null,
    musicFolderAdministrationService: MusicFolderAdministrationService? = null,
    playerService: PlayerService? = null,
    databaseService: DatabaseService? = null,
    videoPlaybackService: VideoPlaybackSessionService? = null,
    trackNoteService: TrackNoteService? = null,
    passwordRecoveryService: PasswordRecoveryService? = null,
    tagEditService: TagEditService? = null,
    artworkSearchService: ArtworkSearchService? = null,
    artworkManagementService: ArtworkManagementService? = null,
    videoBookmarkService: VideoBookmarkService? = null,
    trackLyricsService: TrackLyricsService? = null,
    listeningService: ListeningService? = null,
    auditEventRecorder: AuditEventRecorder? = null,
    auditEventStore: AuditEventStore? = auditEventRecorder as? AuditEventStore,
    eventJournalArchiveService: EventJournalArchiveService? = null,
) {
    val audioTranscoding = transcodingService?.let(::AudioTranscodingService)
    val loginRateLimiter = LoginRateLimiter()
    val recoveryRateLimiter = LoginRateLimiter(maxFailures = 5)
    val scanScope = libraryScanService?.let { CoroutineScope(SupervisorJob() + scanDispatcher) }
    if (scanScope != null) monitor.subscribe(ApplicationStopped) { scanScope.cancel() }
    if (passwordRecoveryService != null) monitor.subscribe(ApplicationStopped) { passwordRecoveryService.close() }
    install(ContentNegotiation) {
        json(KordinatorJson.api)
    }
    install(Authentication) {
        bearer("server-session") {
            authenticate { credentials ->
                authService?.let { withContext(authDispatcher) { it.authenticate(credentials.token) } }
            }
        }
    }
    val api = ApiContext(
        application = this,
        authService = authService,
        libraryScanService = libraryScanService,
        playlistService = playlistService,
        favoriteService = favoriteService,
        mediaFolderService = mediaFolderService,
        mediaCatalogService = mediaCatalogService,
        playQueueService = playQueueService,
        bookmarkService = bookmarkService,
        ratingService = ratingService,
        scrobbleService = scrobbleService,
        randomSearchService = randomSearchService,
        genreSeparators = genreSeparators,
        topSongsService = topSongsService,
        mediaFileService = mediaFileService,
        libraryCatalog = libraryCatalog,
        metadataIssueService = metadataIssueService,
        captionService = captionService,
        shareService = shareService,
        avatarService = avatarService,
        healthContributors = healthContributors,
        healthStatusAggregator = healthStatusAggregator,
        pathWatcherService = pathWatcherService,
        taskSchedulingService = taskSchedulingService,
        cacheManager = cacheManager,
        meterRegistry = meterRegistry,
        statusService = statusService,
        serverInfoService = serverInfoService,
        settingsService = settingsService,
        generalSettingsService = generalSettingsService,
        transcodingService = transcodingService,
        musicFolderAdministrationService = musicFolderAdministrationService,
        playerService = playerService,
        databaseService = databaseService,
        videoPlaybackService = videoPlaybackService,
        trackNoteService = trackNoteService,
        listeningService = listeningService,
        passwordRecoveryService = passwordRecoveryService,
        tagEditService = tagEditService,
        artworkSearchService = artworkSearchService,
        artworkManagementService = artworkManagementService,
        videoBookmarkService = videoBookmarkService,
        audioTranscoding = audioTranscoding,
        loginRateLimiter = loginRateLimiter,
        recoveryRateLimiter = recoveryRateLimiter,
        scanScope = scanScope,
        trackLyricsService = trackLyricsService,
        auditEventRecorder = auditEventRecorder,
        auditEventStore = auditEventStore,
        eventJournalArchiveService = eventJournalArchiveService,
    )
    routing {
        publicRoutes(api)
        if (authService != null) {
            route("/api/v1") {
                authenticate("server-session") {
                    artworkRoutes(api)
                    searchRoutes(api)
                    albumRoutes(api)
                    artistRoutes(api)
                    catalogRoutes(api)
                    trackRoutes(api)
                    trackLyricsRoutes(api)
                    metadataRoutes(api)
                    mediaRoutes(api)
                }
                authRoutes(api)
                authenticate("server-session") {
                    shareRoutes(api)
                    playlistRoutes(api)
                    userProfileRoutes(api)
                    userPlaybackRoutes(api)
                    favoriteRoutes(api)
                    adminStatusRoutes(api)
                    adminEventJournalRoutes(api)
                    adminSettingsRoutes(api)
                    adminPlayerRoutes(api)
                    databaseRoutes(api)
                    adminUserRoutes(api)
                    adminUserManagementRoutes(api)
                    adminUserLibrariesRoutes(api)
                    adminLibraryRoutes(api)
                    libraryScanRoutes(api)
                }
            }
        }
    }
}
