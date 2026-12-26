package su.nnedition.kord.service

/** Пользовательские настройки скробблинга. Секретные значения намеренно никогда не раскрываются здесь. */
data class ScrobblingSettings(
    val lastFmUsername: String?,
    val hasLastFmPassword: Boolean,
    val lastFmEnabled: Boolean,
    val hasListenBrainzToken: Boolean,
    val listenBrainzUrl: String?,
    val listenBrainzEnabled: Boolean,
)
