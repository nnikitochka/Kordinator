package su.nnedition.kord.service

/** Plaintext-bearing value intended only for the server's outbound scrobbling path. */
data class DecryptedScrobblingSettings(
    val lastFmUsername: String?,
    val lastFmPassword: String?,
    val lastFmEnabled: Boolean,
    val listenBrainzToken: String?,
    val listenBrainzUrl: String?,
    val listenBrainzEnabled: Boolean,
)
