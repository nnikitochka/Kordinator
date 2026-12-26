package su.nnedition.kord.domain.user

import java.time.Instant
import su.nnedition.kord.domain.AlbumListType

internal fun defaultSettings(username: String): UserSettings = UserSettings(username).apply {
    changed = Instant.now()
    finalVersionNotificationEnabled = true
    betaVersionNotificationEnabled = false
    songNotificationEnabled = true
    showNowPlayingEnabled = true
    partyModeEnabled = false
    nowPlayingAllowed = true
    autoHidePlayQueue = true
    keyboardShortcutsEnabled = false
    showSideBar = true
    showArtistInfoEnabled = true
    viewAsList = false
    queueFollowingSongs = true
    defaultAlbumList = AlbumListType.RANDOM
    lastFmEnabled = false
    listenBrainzEnabled = false
    playlistVisibility.apply {
        artistVisible = true
        albumVisible = true
        yearVisible = true
        durationVisible = true
        bitRateVisible = true
        formatVisible = true
        fileSizeVisible = true
    }
    mainVisibility.apply {
        trackNumberVisible = true
        artistVisible = true
        durationVisible = true
    }
}
