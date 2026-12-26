package su.nnedition.kord.api

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import su.nnedition.kord.api.module.listening.AcceptedListeningEventsResponse
import su.nnedition.kord.api.module.admin.status.AdminHealthResponse
import su.nnedition.kord.api.module.admin.settings.AdminPlayerResponse
import su.nnedition.kord.api.module.admin.settings.AdminPlayersResponse
import su.nnedition.kord.api.module.admin.settings.AdminTranscodingOption
import su.nnedition.kord.api.module.admin.user.AdminUserDetailsResponse
import su.nnedition.kord.api.module.admin.user.AdminUserResponse
import su.nnedition.kord.api.module.admin.settings.AdvancedSettingsResponse
import su.nnedition.kord.api.module.metadata.AlbumExternalMetadataResponse
import su.nnedition.kord.api.module.metadata.ArtistExternalMetadataResponse
import su.nnedition.kord.api.module.artwork.ArtworkSearchResponse
import su.nnedition.kord.api.module.artwork.ArtworkSelectionRequest
import su.nnedition.kord.api.module.admin.audit.AuditEventPageResponse
import su.nnedition.kord.api.module.admin.audit.AuditEventResponse
import su.nnedition.kord.api.module.user.profile.AvatarResponse
import su.nnedition.kord.api.module.admin.status.CacheStatisticsResponse
import su.nnedition.kord.api.module.user.profile.ChangePasswordRequest
import su.nnedition.kord.api.module.admin.settings.CoverArtSourceValue
import su.nnedition.kord.api.module.admin.library.CreateLibraryRequest
import su.nnedition.kord.api.module.share.CreateShareRequest
import su.nnedition.kord.api.module.admin.user.CreateUserRequest
import su.nnedition.kord.api.module.video.playback.CreateVideoPlaybackRequest
import su.nnedition.kord.api.module.user.profile.CurrentUserResponse
import su.nnedition.kord.api.module.admin.settings.DatabaseOperationStatusResponse
import su.nnedition.kord.api.module.admin.settings.DatabaseOperationsResponse
import su.nnedition.kord.api.module.admin.settings.DatabaseSettingsResponse
import su.nnedition.kord.api.module.artwork.DirectoryArtworkResponse
import su.nnedition.kord.api.module.track.tag.EditTrackTagsRequest
import su.nnedition.kord.api.module.track.tag.EditTrackTagsResponse
import su.nnedition.kord.api.module.artwork.EmbeddedArtworkResponse
import su.nnedition.kord.api.module.admin.audit.EventJournalArchiveSettingsRequest
import su.nnedition.kord.api.module.admin.audit.EventJournalArchiveSettingsResponse
import su.nnedition.kord.api.module.admin.settings.GeneralSettingsPayload
import su.nnedition.kord.api.module.admin.status.HealthComponentResponse
import su.nnedition.kord.api.module.public.HealthResponse
import su.nnedition.kord.api.module.admin.library.LibraryResponse
import su.nnedition.kord.api.module.listening.ListeningHistoryResponse
import su.nnedition.kord.api.module.listening.ListeningIntervalRequest
import su.nnedition.kord.api.module.listening.ListeningIntervalResponse
import su.nnedition.kord.api.module.listening.ListeningSessionResponse
import su.nnedition.kord.api.module.metadata.MetadataIssueKind
import su.nnedition.kord.api.module.metadata.MetadataIssuePageResponse
import su.nnedition.kord.api.module.metadata.MetadataIssueResponse
import su.nnedition.kord.api.module.admin.settings.MusicFolderSettingsEntry
import su.nnedition.kord.api.module.admin.settings.MusicFolderSettingsResponse
import su.nnedition.kord.api.module.admin.status.NowPlayingResponse
import su.nnedition.kord.api.module.listening.OpenListeningSessionRequest
import su.nnedition.kord.api.module.admin.status.PathWatcherResponse
import su.nnedition.kord.api.module.user.playback.PlayQueueResponse
import su.nnedition.kord.api.module.track.TrackSummaryResponse
import su.nnedition.kord.api.module.share.PublicShareResponse
import su.nnedition.kord.api.module.share.PublicShareTrackResponse
import su.nnedition.kord.api.module.listening.RecordListeningIntervalsRequest
import su.nnedition.kord.api.module.admin.user.RenameUserRequest
import su.nnedition.kord.api.module.admin.user.ResetUserPasswordRequest
import su.nnedition.kord.api.module.user.playback.SavePlayQueueRequest
import su.nnedition.kord.api.module.admin.library.ScanResponse
import su.nnedition.kord.api.module.admin.status.ScheduledTaskResponse
import su.nnedition.kord.api.module.scrobble.ScrobbleTrackRequest
import su.nnedition.kord.api.module.scrobble.ScrobblingSettingsRequest
import su.nnedition.kord.api.module.scrobble.ScrobblingSettingsResponse
import su.nnedition.kord.api.module.user.playback.SetTrackNoteRequest
import su.nnedition.kord.api.module.admin.user.SetUserEmailRequest
import su.nnedition.kord.api.module.admin.user.SetUserEnabledRequest
import su.nnedition.kord.api.module.admin.user.SetUserLibrariesRequest
import su.nnedition.kord.api.module.admin.user.SetUserRoleRequest
import su.nnedition.kord.api.module.video.bookmark.SetVideoBookmarkRequest
import su.nnedition.kord.api.module.share.ShareResponse
import su.nnedition.kord.api.module.metadata.TrackExternalMetadataResponse
import su.nnedition.kord.api.module.user.playback.TrackNoteResponse
import su.nnedition.kord.api.module.admin.settings.TranscodingProfileRequest
import su.nnedition.kord.api.module.admin.settings.TranscodingProfileResponse
import su.nnedition.kord.api.module.admin.settings.TranscodingSettingsResponse
import su.nnedition.kord.api.module.admin.status.TransferSampleResponse
import su.nnedition.kord.api.module.admin.status.TransferStatisticsResponse
import su.nnedition.kord.api.module.admin.audit.UnavailableArchiveRangeResponse
import su.nnedition.kord.api.module.admin.settings.UpdateAdvancedSettingsRequest
import su.nnedition.kord.api.module.admin.settings.UpdateDatabaseSettingsRequest
import su.nnedition.kord.api.module.admin.library.UpdateLibraryRequest
import su.nnedition.kord.api.module.admin.settings.UpdateMusicFolderEntry
import su.nnedition.kord.api.module.admin.settings.UpdateMusicFolderSettingsRequest
import su.nnedition.kord.api.module.admin.settings.UpdatePlayerSettingsRequest
import su.nnedition.kord.api.module.share.UpdateShareRequest
import su.nnedition.kord.api.module.admin.settings.UpdateTranscodingSettingsRequest
import su.nnedition.kord.api.module.user.profile.UpdateUserSettingsRequest
import su.nnedition.kord.api.module.admin.library.UploadedLibraryFileResponse
import su.nnedition.kord.api.module.user.profile.UserSettingsResponse
import su.nnedition.kord.api.module.user.profile.UserSettingsVisibility
import su.nnedition.kord.api.module.admin.status.UserTransferStatisticsResponse
import su.nnedition.kord.api.module.video.bookmark.VideoBookmarkPage
import su.nnedition.kord.api.module.video.bookmark.VideoBookmarkResponse
import su.nnedition.kord.api.module.video.caption.VideoCaptionResponse
import su.nnedition.kord.api.module.video.playback.VideoPlaybackSessionResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RemainingApiContractSerializationTest {
    private val json = Json { encodeDefaults = true }

    private inline fun <reified T> golden(raw: String): T {
        val decoded = json.decodeFromString<T>(raw)
        assertEquals(json.parseToJsonElement(raw), json.parseToJsonElement(json.encodeToString(decoded)))
        return decoded
    }

    @Test
    fun adminLibraryAndUsersKeepWireShape() {
        golden<CreateLibraryRequest>("""{"name":"Тест 0","path":"Тест 1"}""")
        golden<LibraryResponse>("""{"id":4000000001,"name":"Тест 1","path":"Тест 2","enabled":false,"createdAt":"Тест 4","scanId":"Тест 5","trackCount":null}""")
        golden<ScanResponse>("""{"id":"Тест 0","libraryId":4000000002,"state":"Тест 2","tracksScanned":4000000004,"errorCount":4000000005,"startedAt":"Тест 5","finishedAt":null}""")
        golden<UpdateLibraryRequest>("""{"name":"Тест 0","path":"Тест 1"}""")
        golden<UploadedLibraryFileResponse>("""{"libraryId":4000000001,"path":"Тест 1","sizeBytes":4000000003}""")
        golden<AdminUserDetailsResponse>("""{"user":{"id":4000000001,"username":"Тест 1","role":"Тест 2","enabled":false,"email":"Тест 4"},"libraryIds":[4000000002,4000000003]}""")
        golden<AdminUserResponse>("""{"id":4000000001,"username":"Тест 1","role":"Тест 2","enabled":false,"email":"Тест 4"}""")
        golden<CreateUserRequest>("""{"username":"Тест 0","password":"Тест 1","role":"Тест 2","email":null}""")
        golden<RenameUserRequest>("""{"username":"Тест 0"}""")
        golden<ResetUserPasswordRequest>("""{"password":"Тест 0"}""")
        golden<SetUserEmailRequest>("""{"email":null}""")
        golden<SetUserEnabledRequest>("""{"enabled":true}""")
        golden<SetUserLibrariesRequest>("""{"libraryIds":[4000000002,4000000003]}""")
        golden<SetUserRoleRequest>("""{"role":"Тест 0"}""")
    }

    @Test
    fun adminSettingsKeepWireShape() {
        golden<AdminPlayerResponse>("""{"id":17,"name":"Тест 1","description":"Тест 2","type":null,"lastSeen":"Тест 4","dynamicIp":false,"autoControlEnabled":true,"m3uBomEnabled":false,"technology":"Тест 8","transcodeScheme":"Тест 9","transcodingIds":[18,19]}""")
        golden<AdminPlayersResponse>("""{"items":[{"id":17,"name":"Тест 1","description":"Тест 2","type":null,"lastSeen":"Тест 4","dynamicIp":false,"autoControlEnabled":true,"m3uBomEnabled":false,"technology":"Тест 8","transcodeScheme":"Тест 9","transcodingIds":[18,19]}],"transcoding":[{"id":17,"name":"Тест 1"}],"schemes":["Тест 1","Тест 2"],"technologies":["Тест 1","Тест 2"]}""")
        golden<AdminTranscodingOption>("""{"id":17,"name":"Тест 1"}""")
        golden<AdvancedSettingsResponse>("""{"downloadLimit":4000000001,"uploadLimit":4000000002,"smtpServer":"Тест 2","smtpEncryption":"Тест 3","smtpPort":"Тест 4","smtpUser":"Тест 5","smtpFrom":"Тест 6","recaptchaSiteKey":"Тест 7","brand":"Тест 8","captchaEnabled":false}""")
        golden<DatabaseOperationsResponse>("""{"backup":{"version":4000000001,"running":false,"failed":true,"message":"Тест 3"},"export":{"version":4000000001,"running":false,"failed":true,"message":"Тест 3"},"import":{"version":4000000001,"running":false,"failed":true,"message":"Тест 3"}}""")
        golden<DatabaseSettingsResponse>("""{"configType":"Тест 0","driver":"Тест 1","url":"Тест 2","username":"Тест 3","jndiName":"Тест 4","mysqlVarcharMaxlength":22,"backupIntervalHours":23,"backupRetentionCount":24,"backuppable":true,"passwordConfigured":false}""")
        golden<MusicFolderSettingsEntry>("""{"id":17,"name":"Тест 1","path":"Тест 2","type":"Тест 3","enabled":true,"exists":false,"overlap":true,"overlapDescription":"Тест 7"}""")
        golden<MusicFolderSettingsResponse>("""{"interval":17,"hour":18,"scanning":true,"fastCache":false,"organizeByFolderStructure":true,"folders":[{"id":17,"name":"Тест 1","path":"Тест 2","type":"Тест 3","enabled":true,"exists":false,"overlap":true,"overlapDescription":"Тест 7"}],"deletedFolders":[{"id":17,"name":"Тест 1","path":"Тест 2","type":"Тест 3","enabled":true,"exists":false,"overlap":true,"overlapDescription":"Тест 7"}],"folderTypes":["Тест 1","Тест 2"],"uploadsFolder":"Тест 8","excludePattern":"Тест 9","ignoreSymbolicLinks":true,"fullScan":false,"clearFullScanAfterScan":true}""")
        golden<TranscodingProfileRequest>("""{"id":null,"name":"Тест 1","sourceFormats":"Тест 2","targetFormat":"Тест 3","step1":"Тест 4","step2":"Тест 5","step3":null,"defaultActive":false}""")
        golden<TranscodingProfileResponse>("""{"id":17,"name":"Тест 1","sourceFormats":"Тест 2","targetFormat":"Тест 3","step1":"Тест 4","step2":"Тест 5","step3":null,"defaultActive":false}""")
        golden<TranscodingSettingsResponse>("""{"brand":"Тест 0","transcodeDirectory":"Тест 1","downsampleCommand":"Тест 2","hlsCommand":"Тест 3","videoImageCommand":"Тест 4","subtitlesExtractionCommand":"Тест 5","estimateTimePadding":4000000007,"estimateBytePadding":4000000008,"profiles":[{"id":17,"name":"Тест 1","sourceFormats":"Тест 2","targetFormat":"Тест 3","step1":"Тест 4","step2":"Тест 5","step3":null,"defaultActive":false}]}""")
        golden<UpdateAdvancedSettingsRequest>("""{"downloadLimit":4000000001,"uploadLimit":4000000002,"smtpServer":"Тест 2","smtpEncryption":"Тест 3","smtpPort":"Тест 4","smtpUser":"Тест 5","smtpFrom":"Тест 6","recaptchaSiteKey":"Тест 7","captchaEnabled":true,"smtpPassword":null,"recaptchaSecretKey":"Тест 10"}""")
        golden<UpdateDatabaseSettingsRequest>("""{"configType":"Тест 0","driver":"Тест 1","url":"Тест 2","username":"Тест 3","jndiName":"Тест 4","password":"Тест 5","clearPassword":true,"mysqlVarcharMaxlength":24,"backupIntervalHours":25,"backupRetentionCount":26}""")
        golden<UpdateMusicFolderEntry>("""{"id":null,"name":"Тест 1","path":"Тест 2","type":"Тест 3","enabled":true,"delete":false}""")
        golden<UpdateMusicFolderSettingsRequest>("""{"interval":17,"hour":18,"fastCache":true,"organizeByFolderStructure":false,"uploadsFolder":"Тест 4","excludePattern":"Тест 5","ignoreSymbolicLinks":true,"fullScan":false,"clearFullScanAfterScan":true,"folders":[{"id":null,"name":"Тест 1","path":"Тест 2","type":"Тест 3","enabled":true,"delete":false}],"newFolder":{"id":null,"name":"Тест 1","path":"Тест 2","type":"Тест 3","enabled":true,"delete":false}}""")
        golden<UpdatePlayerSettingsRequest>("""{"name":"Тест 0","dynamicIp":false,"autoControlEnabled":true,"m3uBomEnabled":false,"technology":"Тест 4","transcodeScheme":"Тест 5","transcodingIds":[18,19]}""")
        golden<UpdateTranscodingSettingsRequest>("""{"profiles":[{"id":null,"name":"Тест 1","sourceFormats":"Тест 2","targetFormat":"Тест 3","step1":"Тест 4","step2":"Тест 5","step3":null,"defaultActive":false}],"deleteIds":[18,19],"downsampleCommand":"Тест 2","hlsCommand":"Тест 3","videoImageCommand":"Тест 4","subtitlesExtractionCommand":"Тест 5","estimateTimePadding":null,"estimateBytePadding":4000000008}""")
        golden<CoverArtSourceValue>("\"FILE_TAG\"")
        golden<CoverArtSourceValue>("\"TAG_FILE\"")
        golden<CoverArtSourceValue>("\"FILE\"")
        golden<CoverArtSourceValue>("\"TAG\"")
        golden<DatabaseOperationStatusResponse>("""{"version":4000000001,"running":false,"failed":true,"message":"Тест 3"}""")
        golden<GeneralSettingsPayload>("""{"musicFileTypes":null,"videoFileTypes":"Тест 1","coverArtFileTypes":"Тест 2","coverArtSource":"TAG","coverArtQuality":21,"coverArtConcurrency":22,"index":null,"ignoredArticles":"Тест 7","genreSeparators":"Тест 8","shortcuts":null,"sortAlbumsByYear":true,"gettingStartedEnabled":false,"welcomeTitle":null,"welcomeSubtitle":"Тест 13","welcomeMessage":"Тест 14","loginMessage":null,"sessionDuration":"Тест 16"}""")
    }

    @Test
    fun adminStatusAndAuditKeepWireShape() {
        golden<AuditEventPageResponse>("""{"events":[{"id":"Тест 0","occurredAt":"Тест 1","category":"Тест 2","action":"Тест 3","initiatorType":"Тест 4","initiatorId":"Тест 5","initiatorName":null,"targetType":"Тест 7","targetId":"Тест 8","targetName":null,"result":"Тест 10","summary":"Тест 11","details":{"key":"Тест 1"},"operationId":"Тест 13"}],"nextCursor":"Тест 1","unavailableArchives":[{"from":"Тест 0","to":"Тест 1"}]}""")
        golden<AuditEventResponse>("""{"id":"Тест 0","occurredAt":"Тест 1","category":"Тест 2","action":"Тест 3","initiatorType":"Тест 4","initiatorId":"Тест 5","initiatorName":null,"targetType":"Тест 7","targetId":"Тест 8","targetName":null,"result":"Тест 10","summary":"Тест 11","details":{"key":"Тест 1"},"operationId":"Тест 13"}""")
        golden<EventJournalArchiveSettingsRequest>("""{"archivePath":"Тест 0","hotDays":18}""")
        golden<AdminHealthResponse>("""{"status":"Тест 0","components":[{"name":"Тест 0","status":"Тест 1","details":{"key":{"value":42,"enabled":true,"missing":null}},"components":[]}]}""")
        golden<CacheStatisticsResponse>("""{"name":"Тест 0","hits":2.5,"misses":3.5,"puts":null,"removals":5.5}""")
        golden<HealthComponentResponse>("""{"name":"Тест 0","status":"Тест 1","details":{"key":{"value":42,"enabled":true,"missing":null}},"components":[]}""")
        golden<NowPlayingResponse>("""{"transferId":null,"playerId":18,"trackId":19,"username":null,"artist":"Тест 4","title":"Тест 5","minutesAgo":4000000007}""")
        golden<PathWatcherResponse>("""{"name":"Тест 0","path":"Тест 1"}""")
        golden<ScheduledTaskResponse>("""{"name":"Тест 0","createdAt":"Тест 1","scheduledBy":"Тест 2","type":null,"firstRun":"Тест 4","lastRun":"Тест 5","nextRun":null}""")
        golden<TransferSampleResponse>("""{"timestamp":4000000001,"bytesTransferred":4000000002}""")
        golden<TransferStatisticsResponse>("""{"type":"Тест 0","username":"Тест 1","playerType":"Тест 2","playerName":null,"path":"Тест 4","bytesTransferred":4000000006,"history":[{"timestamp":4000000001,"bytesTransferred":4000000002}]}""")
        golden<UserTransferStatisticsResponse>("""{"username":"Тест 0","streamed":4000000002,"downloaded":4000000003,"uploaded":4000000004}""")
        golden<EventJournalArchiveSettingsResponse>("""{"archivePath":"Тест 0","hotDays":18,"defaultArchivePath":"Тест 2","lastRunAt":null,"lastRunResult":"Тест 4","lastRunMessage":"Тест 5","running":true}""")
        golden<UnavailableArchiveRangeResponse>("""{"from":"Тест 0","to":"Тест 1"}""")
    }

    @Test
    fun mediaAndListeningKeepWireShape() {
        golden<ArtworkSelectionRequest>("""{"artist":null,"album":"Тест 1","imageUrl":"Тест 2"}""")
        golden<DirectoryArtworkResponse>("""{"directoryId":17,"path":"Тест 1","contentType":"Тест 2","sizeBytes":20}""")
        golden<AcceptedListeningEventsResponse>("""{"acceptedEventIds":["Тест 1","Тест 2"]}""")
        golden<ListeningHistoryResponse>("""{"sessions":[{"sessionId":"Тест 0","trackId":4000000002,"startedAt":"Тест 2","verifiedDurationMs":null,"completedListens":4000000005,"uniqueCoveredMs":4000000006,"totalCoveredMs":4000000007,"intervals":[{"eventId":"Тест 0","startMs":4000000002,"endMs":4000000003,"recordedAt":"Тест 3"}]}]}""")
        golden<ListeningIntervalRequest>("""{"eventId":"Тест 0","sessionId":"Тест 1","trackId":4000000003,"startMs":4000000004,"endMs":4000000005}""")
        golden<ListeningIntervalResponse>("""{"eventId":"Тест 0","startMs":4000000002,"endMs":4000000003,"recordedAt":"Тест 3"}""")
        golden<ListeningSessionResponse>("""{"sessionId":"Тест 0","trackId":4000000002,"startedAt":"Тест 2","verifiedDurationMs":null,"completedListens":4000000005,"uniqueCoveredMs":4000000006,"totalCoveredMs":4000000007,"intervals":[{"eventId":"Тест 0","startMs":4000000002,"endMs":4000000003,"recordedAt":"Тест 3"}]}""")
        golden<OpenListeningSessionRequest>("""{"sessionId":"Тест 0","trackId":4000000002}""")
        golden<RecordListeningIntervalsRequest>("""{"events":[{"eventId":"Тест 0","sessionId":"Тест 1","trackId":4000000003,"startMs":4000000004,"endMs":4000000005}]}""")
        golden<AlbumExternalMetadataResponse>("""{"notes":null,"musicBrainzId":"Тест 1","lastFmUrl":"Тест 2","smallImageUrl":null,"mediumImageUrl":"Тест 4","largeImageUrl":"Тест 5"}""")
        golden<ArtistExternalMetadataResponse>("""{"biography":null,"musicBrainzId":"Тест 1","lastFmUrl":"Тест 2","smallImageUrl":null,"mediumImageUrl":"Тест 4","largeImageUrl":"Тест 5"}""")
        golden<TrackExternalMetadataResponse>("""{"trackId":4000000001,"artist":{"biography":null,"musicBrainzId":"Тест 1","lastFmUrl":"Тест 2","smallImageUrl":null,"mediumImageUrl":"Тест 4","largeImageUrl":"Тест 5"},"album":{"notes":null,"musicBrainzId":"Тест 1","lastFmUrl":"Тест 2","smallImageUrl":null,"mediumImageUrl":"Тест 4","largeImageUrl":"Тест 5"}}""")
        golden<HealthResponse>("""{"status":"Тест 0"}""")
        golden<CreateShareRequest>("""{"trackIds":[4000000002,4000000003],"description":"Тест 1","expiresAt":"Тест 2"}""")
        golden<PublicShareResponse>("""{"description":null,"expiresAt":"Тест 1","tracks":[{"track":{"id":4000000001,"libraryId":4000000002,"relativePath":"Тест 2","title":"Тест 3","artist":"Тест 4","album":"Тест 5","albumArtist":null,"durationSeconds":24,"sizeBytes":4000000009,"modifiedAt":null,"discNumber":27,"trackNumber":28,"year":null,"genre":"Тест 13","releaseDate":"Тест 14","accentColor":null,"artists":["Тест 1","Тест 2"],"albumId":null,"artistIds":[],"albumArtistId":null},"streamUrl":"Тест 1"}]}""")
        golden<PublicShareTrackResponse>("""{"track":{"id":4000000001,"libraryId":4000000002,"relativePath":"Тест 2","title":"Тест 3","artist":"Тест 4","album":"Тест 5","albumArtist":null,"durationSeconds":24,"sizeBytes":4000000009,"modifiedAt":null,"discNumber":27,"trackNumber":28,"year":null,"genre":"Тест 13","releaseDate":"Тест 14","accentColor":null,"artists":["Тест 1","Тест 2"],"albumId":null,"artistIds":[],"albumArtistId":null},"streamUrl":"Тест 1"}""")
        golden<ShareResponse>("""{"id":4000000001,"trackIds":[4000000002,4000000003],"description":"Тест 2","createdAt":"Тест 3","expiresAt":"Тест 4","visitCount":4000000006,"lastVisitedAt":null,"token":"Тест 7","tracks":[{"id":4000000001,"libraryId":4000000002,"relativePath":"Тест 2","title":"Тест 3","artist":"Тест 4","album":"Тест 5","albumArtist":null,"durationSeconds":24,"sizeBytes":4000000009,"modifiedAt":null,"discNumber":27,"trackNumber":28,"year":null,"genre":"Тест 13","releaseDate":"Тест 14","accentColor":null,"artists":["Тест 1","Тест 2"],"albumId":null,"artistIds":[],"albumArtistId":null}]}""")
        golden<UpdateShareRequest>("""{"description":null,"expiresAt":"Тест 1"}""")
        golden<EditTrackTagsRequest>("""{"artist":null,"album":"Тест 1","title":"Тест 2","genre":null,"track":21,"year":22,"releaseDate":null,"albumArtist":"Тест 7"}""")
        golden<EditTrackTagsResponse>("""{"result":"Тест 0"}""")
        golden<ArtworkSearchResponse>("""{"imageUrl":"Тест 0","artist":"Тест 1","album":"Тест 2"}""")
        golden<EmbeddedArtworkResponse>("""{"trackId":17}""")
        golden<MetadataIssueKind>("\"INCOMPLETE_RELEASE_DATE\"")
        golden<MetadataIssueKind>("\"MISSING_COVER\"")
        golden<MetadataIssueKind>("\"MISSING_ALBUM_ARTIST\"")
        golden<MetadataIssuePageResponse>("""{"items":[{"trackId":17,"directoryId":18,"libraryId":19,"relativePath":"Тест 3","title":"Тест 4","artist":"Тест 5","album":null,"albumArtist":"Тест 7","releaseDate":"Тест 8","issueTypes":["MISSING_COVER"]}],"limit":18,"offset":19,"hasMore":false}""")
        golden<MetadataIssueResponse>("""{"trackId":17,"directoryId":18,"libraryId":19,"relativePath":"Тест 3","title":"Тест 4","artist":"Тест 5","album":null,"albumArtist":"Тест 7","releaseDate":"Тест 8","issueTypes":["MISSING_COVER"]}""")
    }

    @Test
    fun profileAndPlaybackKeepWireShape() {
        golden<ScrobbleTrackRequest>("""{"time":null,"submission":false}""")
        golden<ScrobblingSettingsRequest>("""{"lastFmEnabled":true,"lastFmUsername":"Тест 1","lastFmPassword":"Тест 2","listenBrainzEnabled":false,"listenBrainzToken":"Тест 4","listenBrainzUrl":"Тест 5"}""")
        golden<ScrobblingSettingsResponse>("""{"lastFmEnabled":true,"lastFmUsername":"Тест 1","hasLastFmPassword":true,"listenBrainzEnabled":false,"hasListenBrainzToken":true,"listenBrainzUrl":"Тест 5"}""")
        golden<PlayQueueResponse>("""{"trackIds":[4000000002,4000000003],"currentTrackId":4000000002,"positionMillis":4000000003,"updatedAt":null,"tracks":[{"id":4000000001,"title":"Тест 1","artist":"Тест 2","album":null,"durationSeconds":21,"artists":["Тест 2"],"artistIds":["1"],"albumId":null,"albumArtistId":null}]}""")
        golden<TrackSummaryResponse>("""{"id":4000000001,"title":"Тест 1","artist":"Тест 2","album":null,"durationSeconds":21,"artists":["Тест 2"],"artistIds":["1"],"albumId":null,"albumArtistId":null}""")
        golden<SavePlayQueueRequest>("""{"trackIds":[4000000002,4000000003],"currentTrackId":4000000002,"positionMillis":4000000003}""")
        golden<SetTrackNoteRequest>("""{"note":"Тест 0"}""")
        golden<TrackNoteResponse>("""{"trackId":4000000001,"note":"Тест 1","createdAt":"Тест 2","updatedAt":null}""")
        golden<AvatarResponse>("""{"width":17,"height":18,"sizeBytes":19}""")
        golden<ChangePasswordRequest>("""{"currentPassword":"Тест 0","newPassword":"Тест 1"}""")
        golden<CurrentUserResponse>("""{"id":4000000001,"username":"Тест 1","role":"Тест 2"}""")
        golden<UpdateUserSettingsRequest>("""{"themeId":null,"locale":"Тест 1","defaultAlbumList":"Тест 2","transcodeScheme":null,"showNowPlayingEnabled":true,"showArtistInfoEnabled":false,"finalVersionNotificationEnabled":null,"betaVersionNotificationEnabled":false,"songNotificationEnabled":true,"keyboardShortcutsEnabled":null,"autoHidePlayQueue":true,"showSideBar":false,"viewAsList":null,"queueFollowingSongs":false,"lastFmEnabled":true,"listenBrainzEnabled":null,"listenBrainzUrl":"Тест 16","partyModeEnabled":false,"nowPlayingAllowed":null,"paginationSizeFiles":36,"paginationSizeFolders":37,"paginationSizePlaylist":null,"paginationSizePlayqueue":39,"paginationSizeBookmarks":40,"autoBookmark":null,"audioBookmarkFrequency":42,"videoBookmarkFrequency":43,"searchCount":null,"mainVisibility":{"trackNumberVisible":true,"discNumberVisible":false,"artistVisible":true,"albumArtistVisible":false,"albumVisible":true,"genreVisible":false,"yearVisible":true,"bitRateVisible":false,"durationVisible":true,"formatVisible":false,"fileSizeVisible":true,"headerVisible":false,"playCountVisible":true,"lastPlayedVisible":false,"createdVisible":true,"changedVisible":false,"lastScannedVisible":true,"entryTypeVisible":false},"playlistVisibility":{"trackNumberVisible":true,"discNumberVisible":false,"artistVisible":true,"albumArtistVisible":false,"albumVisible":true,"genreVisible":false,"yearVisible":true,"bitRateVisible":false,"durationVisible":true,"formatVisible":false,"fileSizeVisible":true,"headerVisible":false,"playCountVisible":true,"lastPlayedVisible":false,"createdVisible":true,"changedVisible":false,"lastScannedVisible":true,"entryTypeVisible":false},"playqueueVisibility":{"trackNumberVisible":true,"discNumberVisible":false,"artistVisible":true,"albumArtistVisible":false,"albumVisible":true,"genreVisible":false,"yearVisible":true,"bitRateVisible":false,"durationVisible":true,"formatVisible":false,"fileSizeVisible":true,"headerVisible":false,"playCountVisible":true,"lastPlayedVisible":false,"createdVisible":true,"changedVisible":false,"lastScannedVisible":true,"entryTypeVisible":false}}""")
        golden<UserSettingsResponse>("""{"username":null,"locale":"Тест 1","themeId":"Тест 2","defaultAlbumList":"Тест 3","transcodeScheme":"Тест 4","selectedMusicFolderId":22,"showNowPlayingEnabled":true,"showArtistInfoEnabled":false,"nowPlayingAllowed":true,"partyModeEnabled":false,"queueFollowingSongs":true,"finalVersionNotificationEnabled":false,"betaVersionNotificationEnabled":true,"songNotificationEnabled":false,"keyboardShortcutsEnabled":true,"autoHidePlayQueue":false,"showSideBar":true,"viewAsList":false,"lastFmEnabled":true,"listenBrainzEnabled":false,"listenBrainzUrl":"Тест 20","avatarScheme":"Тест 21","systemAvatarId":39,"paginationSizeFiles":40,"paginationSizeFolders":41,"paginationSizePlaylist":42,"paginationSizePlayqueue":43,"paginationSizeBookmarks":44,"autoBookmark":true,"audioBookmarkFrequency":46,"videoBookmarkFrequency":47,"searchCount":48,"mainVisibility":{"trackNumberVisible":true,"discNumberVisible":false,"artistVisible":true,"albumArtistVisible":false,"albumVisible":true,"genreVisible":false,"yearVisible":true,"bitRateVisible":false,"durationVisible":true,"formatVisible":false,"fileSizeVisible":true,"headerVisible":false,"playCountVisible":true,"lastPlayedVisible":false,"createdVisible":true,"changedVisible":false,"lastScannedVisible":true,"entryTypeVisible":false},"playlistVisibility":{"trackNumberVisible":true,"discNumberVisible":false,"artistVisible":true,"albumArtistVisible":false,"albumVisible":true,"genreVisible":false,"yearVisible":true,"bitRateVisible":false,"durationVisible":true,"formatVisible":false,"fileSizeVisible":true,"headerVisible":false,"playCountVisible":true,"lastPlayedVisible":false,"createdVisible":true,"changedVisible":false,"lastScannedVisible":true,"entryTypeVisible":false},"playqueueVisibility":{"trackNumberVisible":true,"discNumberVisible":false,"artistVisible":true,"albumArtistVisible":false,"albumVisible":true,"genreVisible":false,"yearVisible":true,"bitRateVisible":false,"durationVisible":true,"formatVisible":false,"fileSizeVisible":true,"headerVisible":false,"playCountVisible":true,"lastPlayedVisible":false,"createdVisible":true,"changedVisible":false,"lastScannedVisible":true,"entryTypeVisible":false},"changedAt":"Тест 35"}""")
        golden<SetVideoBookmarkRequest>("""{"positionMillis":4000000001,"comment":"Тест 1"}""")
        golden<VideoBookmarkPage>("""{"items":[{"videoId":17,"positionMillis":4000000002,"comment":"Тест 2","createdAt":"Тест 3","updatedAt":"Тест 4"}],"count":18}""")
        golden<VideoBookmarkResponse>("""{"videoId":17,"positionMillis":4000000002,"comment":"Тест 2","createdAt":"Тест 3","updatedAt":"Тест 4"}""")
        golden<VideoCaptionResponse>("""{"id":"Тест 0","location":"Тест 1","format":"Тест 2","language":"Тест 3","href":"Тест 4"}""")
        golden<CreateVideoPlaybackRequest>("""{"bitrateKbps":17,"width":18,"height":19,"audioTrack":null}""")
        golden<UserSettingsVisibility>("""{"trackNumberVisible":true,"discNumberVisible":false,"artistVisible":true,"albumArtistVisible":false,"albumVisible":true,"genreVisible":false,"yearVisible":true,"bitRateVisible":false,"durationVisible":true,"formatVisible":false,"fileSizeVisible":true,"headerVisible":false,"playCountVisible":true,"lastPlayedVisible":false,"createdVisible":true,"changedVisible":false,"lastScannedVisible":true,"entryTypeVisible":false}""")
        golden<VideoPlaybackSessionResponse>("""{"id":"Тест 0","videoId":18,"playlistUrl":"Тест 2","expiresAt":"Тест 3"}""")
    }

    @Test
    fun defaultsAndStrictRequestSemanticsStayCompatible() {
        assertEquals(90, json.decodeFromString<EventJournalArchiveSettingsRequest>("{}").hotDays)
        assertEquals("USER", json.decodeFromString<CreateUserRequest>("""{"username":"u","password":"fixture"}""").role)
        assertEquals(2_000, json.decodeFromString<CreateVideoPlaybackRequest>("{}").bitrateKbps)
        val emptyPatch = json.decodeFromString<UpdateUserSettingsRequest>("{}")
        assertFalse(emptyPatch.hasChanges())
        assertNull(emptyPatch.mainVisibility)
        val patch = json.decodeFromString<UpdateUserSettingsRequest>("""{"mainVisibility":{"trackNumberVisible":true,"artistVisible":false}}""")
        assertTrue(patch.hasChanges())
        assertEquals(UserSettingsVisibility(trackNumberVisible = true, artistVisible = false), patch.mainVisibility)
        assertTrue(UserSettingsVisibility().albumVisible)
        assertTrue(UserSettingsVisibility().artistVisible)
        assertTrue(UserSettingsVisibility().durationVisible)
        assertFalse(UserSettingsVisibility().albumArtistVisible)
        assertEquals(GeneralSettingsPayload(), json.decodeFromString<GeneralSettingsPayload>("{}"))
        golden<DatabaseOperationsResponse>("""{"backup":null,"export":null,"import":null}""")
        assertFailsWith<SerializationException> { json.decodeFromString<GeneralSettingsPayload>("""{"coverArtSource":"UNKNOWN"}""") }
        assertFailsWith<SerializationException> { json.decodeFromString<GeneralSettingsPayload>("""{"unknown":true}""") }
        assertFailsWith<SerializationException> { json.decodeFromString<CurrentUserResponse>("""{"id":1,"role":"USER"}""") }
    }
}
