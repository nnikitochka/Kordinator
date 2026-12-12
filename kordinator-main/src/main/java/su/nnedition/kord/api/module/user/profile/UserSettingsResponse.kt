package su.nnedition.kord.api.module.user.profile

import kotlinx.serialization.Serializable

import su.nnedition.kord.domain.user.UserSettings

@Serializable
data class UserSettingsResponse(
    val username: String?,
    val locale: String?,
    val themeId: String?,
    val defaultAlbumList: String,
    val transcodeScheme: String,
    val selectedMusicFolderId: Int,
    val showNowPlayingEnabled: Boolean,
    val showArtistInfoEnabled: Boolean,
    val nowPlayingAllowed: Boolean,
    val partyModeEnabled: Boolean,
    val queueFollowingSongs: Boolean,
    val finalVersionNotificationEnabled: Boolean,
    val betaVersionNotificationEnabled: Boolean,
    val songNotificationEnabled: Boolean,
    val keyboardShortcutsEnabled: Boolean,
    val autoHidePlayQueue: Boolean,
    val showSideBar: Boolean,
    val viewAsList: Boolean,
    val lastFmEnabled: Boolean,
    val listenBrainzEnabled: Boolean,
    val listenBrainzUrl: String?,
    val avatarScheme: String,
    val systemAvatarId: Int?,
    val paginationSizeFiles: Int,
    val paginationSizeFolders: Int,
    val paginationSizePlaylist: Int,
    val paginationSizePlayqueue: Int,
    val paginationSizeBookmarks: Int,
    val autoBookmark: Boolean,
    val audioBookmarkFrequency: Int,
    val videoBookmarkFrequency: Int,
    val searchCount: Int,
    val mainVisibility: UserSettings.Visibility,
    val playlistVisibility: UserSettings.Visibility,
    val playqueueVisibility: UserSettings.Visibility,
    val changedAt: String,
)
