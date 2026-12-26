package su.nnedition.kord.api.support

import su.nnedition.kord.domain.user.UserSettings
import su.nnedition.kord.api.module.user.profile.UserSettingsResponse
import su.nnedition.kord.api.module.user.profile.UserSettingsVisibility

internal fun UserSettings.toUserSettingsResponse() = UserSettingsResponse(
    username, locale?.toLanguageTag(), themeId, defaultAlbumList.id, transcodeScheme.name, selectedMusicFolderId,
    showNowPlayingEnabled, showArtistInfoEnabled, nowPlayingAllowed, partyModeEnabled, queueFollowingSongs,
    finalVersionNotificationEnabled, betaVersionNotificationEnabled, songNotificationEnabled,
    keyboardShortcutsEnabled, autoHidePlayQueue, showSideBar, viewAsList, lastFmEnabled, listenBrainzEnabled,
    listenBrainzUrl, avatarScheme.name, systemAvatarId, paginationSizeFiles, paginationSizeFolders,
    paginationSizePlaylist, paginationSizePlayqueue, paginationSizeBookmarks, autoBookmark,
    audioBookmarkFrequency, videoBookmarkFrequency, searchCount, mainVisibility.toResponse(), playlistVisibility.toResponse(),
    playqueueVisibility.toResponse(), changed.toString(),
)

internal fun UserSettings.Visibility.toResponse() = UserSettingsVisibility(
    trackNumberVisible = trackNumberVisible,
    discNumberVisible = discNumberVisible,
    artistVisible = artistVisible,
    albumArtistVisible = albumArtistVisible,
    albumVisible = albumVisible,
    genreVisible = genreVisible,
    yearVisible = yearVisible,
    bitRateVisible = bitRateVisible,
    durationVisible = durationVisible,
    formatVisible = formatVisible,
    fileSizeVisible = fileSizeVisible,
    headerVisible = headerVisible,
    playCountVisible = playCountVisible,
    lastPlayedVisible = lastPlayedVisible,
    createdVisible = createdVisible,
    changedVisible = changedVisible,
    lastScannedVisible = lastScannedVisible,
    entryTypeVisible = entryTypeVisible,
)

internal fun UserSettingsVisibility.toDomain() = UserSettings.Visibility().also { value ->
    value.trackNumberVisible = trackNumberVisible
    value.discNumberVisible = discNumberVisible
    value.artistVisible = artistVisible
    value.albumArtistVisible = albumArtistVisible
    value.albumVisible = albumVisible
    value.genreVisible = genreVisible
    value.yearVisible = yearVisible
    value.bitRateVisible = bitRateVisible
    value.durationVisible = durationVisible
    value.formatVisible = formatVisible
    value.fileSizeVisible = fileSizeVisible
    value.headerVisible = headerVisible
    value.playCountVisible = playCountVisible
    value.lastPlayedVisible = lastPlayedVisible
    value.createdVisible = createdVisible
    value.changedVisible = changedVisible
    value.lastScannedVisible = lastScannedVisible
    value.entryTypeVisible = entryTypeVisible
}
