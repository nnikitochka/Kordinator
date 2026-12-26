package su.nnedition.kord.api.support

import su.nnedition.kord.api.module.admin.settings.CoverArtSourceValue
import su.nnedition.kord.api.module.admin.settings.GeneralSettingsPayload
import su.nnedition.kord.command.GeneralSettingsCommand
import su.nnedition.kord.domain.CoverArtSource

internal fun GeneralSettingsCommand.toResponse() = GeneralSettingsPayload(
    musicFileTypes = musicFileTypes,
    videoFileTypes = videoFileTypes,
    coverArtFileTypes = coverArtFileTypes,
    coverArtSource = coverArtSource?.let { CoverArtSourceValue.valueOf(it.name) },
    coverArtQuality = coverArtQuality,
    coverArtConcurrency = coverArtConcurrency,
    index = index,
    ignoredArticles = ignoredArticles,
    genreSeparators = genreSeparators,
    shortcuts = shortcuts,
    sortAlbumsByYear = sortAlbumsByYear,
    gettingStartedEnabled = gettingStartedEnabled,
    welcomeTitle = welcomeTitle,
    welcomeSubtitle = welcomeSubtitle,
    welcomeMessage = welcomeMessage,
    loginMessage = loginMessage,
    sessionDuration = sessionDuration,
)

internal fun GeneralSettingsPayload.toCommand() = GeneralSettingsCommand().also { value ->
    value.musicFileTypes = musicFileTypes
    value.videoFileTypes = videoFileTypes
    value.coverArtFileTypes = coverArtFileTypes
    value.coverArtSource = coverArtSource?.let { CoverArtSource.valueOf(it.name) }
    value.coverArtQuality = coverArtQuality
    value.coverArtConcurrency = coverArtConcurrency
    value.index = index
    value.ignoredArticles = ignoredArticles
    value.genreSeparators = genreSeparators
    value.shortcuts = shortcuts
    value.sortAlbumsByYear = sortAlbumsByYear
    value.gettingStartedEnabled = gettingStartedEnabled
    value.welcomeTitle = welcomeTitle
    value.welcomeSubtitle = welcomeSubtitle
    value.welcomeMessage = welcomeMessage
    value.loginMessage = loginMessage
    value.sessionDuration = sessionDuration
}
