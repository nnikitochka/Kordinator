package su.nnedition.kord.service

/** User-facing scrobbling settings. Secret values are deliberately never exposed here. */
data class ScrobblingSettings(
    val lastFmUsername: String?,
    val hasLastFmPassword: Boolean,
    val lastFmEnabled: Boolean,
    val hasListenBrainzToken: Boolean,
    val listenBrainzUrl: String?,
    val listenBrainzEnabled: Boolean,
)
