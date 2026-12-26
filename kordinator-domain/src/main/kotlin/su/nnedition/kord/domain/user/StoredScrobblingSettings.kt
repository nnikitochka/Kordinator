package su.nnedition.kord.domain.user

/** Хранимые настройки; секреты представлены только шифротекстом. */
data class StoredScrobblingSettings(
    val username: String?,
    val passwordCiphertext: String?,
    val lastFmEnabled: Boolean,
    val tokenCiphertext: String?,
    val url: String?,
    val listenBrainzEnabled: Boolean,
)
