package su.nnedition.kord.api.module.admin.settings

import kotlinx.serialization.Serializable

@Serializable
data class GeneralSettingsPayload(
    val musicFileTypes: String? = null,
    val videoFileTypes: String? = null,
    val coverArtFileTypes: String? = null,
    val coverArtSource: CoverArtSourceValue? = null,
    val coverArtQuality: Int? = null,
    val coverArtConcurrency: Int? = null,
    val index: String? = null,
    val ignoredArticles: String? = null,
    val genreSeparators: String? = null,
    val shortcuts: String? = null,
    val sortAlbumsByYear: Boolean = false,
    val gettingStartedEnabled: Boolean = false,
    val welcomeTitle: String? = null,
    val welcomeSubtitle: String? = null,
    val welcomeMessage: String? = null,
    val loginMessage: String? = null,
    val sessionDuration: String? = null,
)
