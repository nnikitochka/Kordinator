package su.nnedition.kord.service

data class ScrobblingSettingsInput(
    val lastFmUsername: String?,
    val lastFmPassword: String?,
    val lastFmEnabled: Boolean,
    val listenBrainzToken: String?,
    val listenBrainzUrl: String?,
    val listenBrainzEnabled: Boolean,
)
