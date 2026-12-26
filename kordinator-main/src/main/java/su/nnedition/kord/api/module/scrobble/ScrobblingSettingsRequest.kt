package su.nnedition.kord.api.module.scrobble

import kotlinx.serialization.Serializable

@Serializable
data class ScrobblingSettingsRequest(
    val lastFmEnabled: Boolean = false,
    val lastFmUsername: String? = null,
    val lastFmPassword: String? = null,
    val listenBrainzEnabled: Boolean = false,
    val listenBrainzToken: String? = null,
    val listenBrainzUrl: String? = null,
)
