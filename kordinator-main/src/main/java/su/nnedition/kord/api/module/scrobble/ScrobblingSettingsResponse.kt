package su.nnedition.kord.api.module.scrobble

import kotlinx.serialization.Serializable

@Serializable
data class ScrobblingSettingsResponse(
    val lastFmEnabled: Boolean,
    val lastFmUsername: String?,
    val hasLastFmPassword: Boolean,
    val listenBrainzEnabled: Boolean,
    val hasListenBrainzToken: Boolean,
    val listenBrainzUrl: String?,
)
