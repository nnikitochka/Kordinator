package su.nnedition.kord.service

import su.nnedition.kord.command.GeneralSettingsCommand

/** Читает и применяет общие настройки сервера. */
class GeneralSettingsAdministrationService(
    private val settingsService: SettingsService,
) {
    val settings: GeneralSettingsCommand
        get() {
            val command = GeneralSettingsCommand()
            command.coverArtFileTypes = settingsService.getCoverArtFileTypes()
            command.coverArtSource = settingsService.getCoverArtSource()
            command.coverArtConcurrency = settingsService.getCoverArtConcurrency()
            command.coverArtQuality = settingsService.getCoverArtQuality()
            command.ignoredArticles = settingsService.getIgnoredArticles()
            command.genreSeparators = settingsService.getGenreSeparators()
            command.shortcuts = settingsService.getShortcuts()
            command.index = settingsService.getIndexString()
            command.musicFileTypes = settingsService.getMusicFileTypes()
            command.videoFileTypes = settingsService.getVideoFileTypes()
            command.sortAlbumsByYear = settingsService.isSortAlbumsByYear()
            command.gettingStartedEnabled = settingsService.isGettingStartedEnabled()
            command.welcomeTitle = settingsService.getWelcomeTitle()
            command.welcomeSubtitle = settingsService.getWelcomeSubtitle()
            command.welcomeMessage = settingsService.getWelcomeMessage()
            command.loginMessage = settingsService.getLoginMessage()
            command.sessionDuration = settingsService.getSessionDuration()

            return command
        }

    fun save(command: GeneralSettingsCommand) {
        // Изменение источника обложек требует как минимум одного полного сканирования.
        if (settingsService.getCoverArtSource() != command.coverArtSource && !settingsService.getFullScan()) {
            settingsService.setFullScan(true)
            settingsService.setClearFullScanSettingAfterScan(true)
        }

        settingsService.setIndexString(command.index)
        settingsService.setIgnoredArticles(command.ignoredArticles)
        settingsService.setGenreSeparators(command.genreSeparators)
        settingsService.setShortcuts(command.shortcuts)
        settingsService.setMusicFileTypes(command.musicFileTypes)
        settingsService.setVideoFileTypes(command.videoFileTypes)
        settingsService.setCoverArtFileTypes(command.coverArtFileTypes)
        settingsService.setCoverArtSource(requireNotNull(command.coverArtSource))
        settingsService.setCoverArtConcurrency(command.coverArtConcurrency)
        settingsService.setCoverArtQuality(command.coverArtQuality)
        settingsService.setSortAlbumsByYear(command.sortAlbumsByYear)
        settingsService.setGettingStartedEnabled(command.gettingStartedEnabled)
        settingsService.setWelcomeTitle(command.welcomeTitle)
        settingsService.setWelcomeSubtitle(command.welcomeSubtitle)
        settingsService.setWelcomeMessage(command.welcomeMessage)
        settingsService.setLoginMessage(command.loginMessage)
        settingsService.setSessionDuration(command.sessionDuration)
        settingsService.save()
    }
}
