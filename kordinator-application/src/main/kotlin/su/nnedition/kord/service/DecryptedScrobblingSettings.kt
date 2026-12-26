package su.nnedition.kord.service

/** Значение с незашифрованными данными, предназначенное только для отправки скробблов сервером. */
data class DecryptedScrobblingSettings(
    val lastFmUsername: String?,
    val lastFmPassword: String?,
    val lastFmEnabled: Boolean,
    val listenBrainzToken: String?,
    val listenBrainzUrl: String?,
    val listenBrainzEnabled: Boolean,
)
