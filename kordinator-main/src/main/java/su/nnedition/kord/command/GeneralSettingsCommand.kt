package su.nnedition.kord.command

import kotlinx.serialization.Serializable

import su.nnedition.kord.domain.CoverArtSource
import su.nnedition.kord.domain.Theme

/** Общие настройки сервера, передаваемые через административный API. */
@Serializable
class GeneralSettingsCommand {
    var musicFileTypes: String? = null
    var videoFileTypes: String? = null
    var coverArtFileTypes: String? = null
    var coverArtSource: CoverArtSource? = null
    var coverArtQuality: Int? = null
    var coverArtConcurrency: Int? = null
    var index: String? = null
    var ignoredArticles: String? = null
    var genreSeparators: String? = null
    var shortcuts: String? = null
    var sortAlbumsByYear: Boolean = false
    var gettingStartedEnabled: Boolean = false
    var welcomeTitle: String? = null
    var welcomeSubtitle: String? = null
    var welcomeMessage: String? = null
    var loginMessage: String? = null
    var sessionDuration: String? = null
    var localeIndex: String? = null
    var locales: Array<String>? = null
    var themeIndex: String? = null
    var themes: Array<Theme>? = null

    fun isSortAlbumsByYear(): Boolean = sortAlbumsByYear

    fun isGettingStartedEnabled(): Boolean = gettingStartedEnabled

    /** Сохранено как пустая операция для вызывающего кода, который по-прежнему устанавливает это устаревшее свойство команды. */
    fun setReloadNeeded(@Suppress("UNUSED_PARAMETER") reloadNeeded: Boolean) = Unit
}
