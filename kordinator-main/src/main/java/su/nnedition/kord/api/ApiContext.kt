package su.nnedition.kord.api

import io.ktor.server.application.Application
import io.micrometer.core.instrument.MeterRegistry
import javax.cache.CacheManager
import kotlinx.coroutines.CoroutineScope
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
import su.nnedition.kord.service.library.LibraryAdministrationService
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

class ApiContext(
    val application: Application,
    val authService: LocalAuthService?,
    val libraryScanService: LibraryScanService?,
    val playlistService: UserPlaylistService?,
    val favoriteService: FavoriteService?,
    val mediaFolderService: MediaFolderService?,
    val mediaCatalogService: KtorCoreMediaCatalogService?,
    val playQueueService: SavedPlayQueueService?,
    val bookmarkService: TrackBookmarkService?,
    val ratingService: UserRatingService?,
    val scrobbleService: ScrobbleService?,
    val randomSearchService: SearchService?,
    val genreSeparators: String,
    val topSongsService: LastFmService?,
    val mediaFileService: MediaFileService?,
    val libraryCatalog: LibraryCatalogService?,
    val metadataIssueService: MetadataIssueService?,
    val captionService: CaptionService?,
    val shareService: CatalogShareService?,
    val avatarService: UserAvatarService?,
    val healthContributors: HealthContributorRegistry?,
    val healthStatusAggregator: StatusAggregator?,
    val pathWatcherService: PathWatcherService?,
    val taskSchedulingService: TaskSchedulingService?,
    val cacheManager: CacheManager?,
    val meterRegistry: MeterRegistry?,
    val statusService: StatusService?,
    val serverInfoService: ServerInfoService?,
    val settingsService: SettingsService?,
    val generalSettingsService: GeneralSettingsAdministrationService?,
    val transcodingService: TranscodingService?,
    val musicFolderAdministrationService: MusicFolderAdministrationService?,
    val playerService: PlayerService?,
    val databaseService: DatabaseService?,
    val videoPlaybackService: VideoPlaybackSessionService?,
    val trackNoteService: TrackNoteService?,
    val listeningService: ListeningService?,
    val passwordRecoveryService: PasswordRecoveryService?,
    val tagEditService: TagEditService?,
    val artworkSearchService: ArtworkSearchService?,
    val artworkManagementService: ArtworkManagementService?,
    val videoBookmarkService: VideoBookmarkService?,
    val audioTranscoding: AudioTranscodingService?,
    val loginRateLimiter: LoginRateLimiter,
    val recoveryRateLimiter: LoginRateLimiter,
    val scanScope: CoroutineScope?,
    val trackLyricsService: TrackLyricsService? = null,
    val auditEventRecorder: AuditEventRecorder? = null,
    val auditEventStore: AuditEventStore? = null,
    val eventJournalArchiveService: EventJournalArchiveService? = null,
) {
    internal val libraryAdministration = mediaFolderService?.let {
        LibraryAdministrationService(it, authService, libraryScanService.takeIf { scanScope != null })
    }
}
