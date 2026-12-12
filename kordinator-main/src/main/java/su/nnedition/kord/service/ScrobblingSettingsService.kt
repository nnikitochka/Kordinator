package su.nnedition.kord.service

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import java.security.SecureRandom
import java.sql.ResultSet
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.sql.DataSource

/** User-facing scrobbling settings. Secret values are deliberately never exposed here. */
data class ScrobblingSettings(
    val lastFmUsername: String?,
    val hasLastFmPassword: Boolean,
    val lastFmEnabled: Boolean,
    val hasListenBrainzToken: Boolean,
    val listenBrainzUrl: String?,
    val listenBrainzEnabled: Boolean,
)

data class ScrobblingSettingsInput(
    val lastFmUsername: String?,
    val lastFmPassword: String?,
    val lastFmEnabled: Boolean,
    val listenBrainzToken: String?,
    val listenBrainzUrl: String?,
    val listenBrainzEnabled: Boolean,
)

/** Plaintext-bearing value intended only for the server's outbound scrobbling path. */
data class DecryptedScrobblingSettings(
    val lastFmUsername: String?,
    val lastFmPassword: String?,
    val lastFmEnabled: Boolean,
    val listenBrainzToken: String?,
    val listenBrainzUrl: String?,
    val listenBrainzEnabled: Boolean,
)

/** Stores per-local-user scrobbling configuration with AES-GCM protected credentials. */
class ScrobblingSettingsService(private val dataSource: DataSource, private val home: Path) {
    private val key: ByteArray by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val path = home.resolve(KEY_FILE)
        if (!Files.exists(path)) {
            val encryptedDataExists = dataSource.connection.use { connection ->
                connection.prepareStatement("SELECT 1 FROM local_user_scrobbling_settings WHERE lastfm_password_ciphertext IS NOT NULL OR listenbrainz_token_ciphertext IS NOT NULL").use { statement ->
                    statement.executeQuery().use { it.next() }
                }
            }
            check(!encryptedDataExists) { "Scrobbling encryption key is missing while encrypted data exists" }
        }
        loadOrCreateKey(path)
    }

    fun get(userId: Long): ScrobblingSettings? = readRow(userId)?.let {
        ScrobblingSettings(it.username, it.password != null, it.lastFmEnabled, it.token != null, it.url, it.listenBrainzEnabled)
    }

    @Synchronized
    fun updateOptions(userId: Long, lastFmEnabled: Boolean?, listenBrainzEnabled: Boolean?, listenBrainzUrl: String?) {
        val current = load(userId)
        save(userId, ScrobblingSettingsInput(
            current?.lastFmUsername, current?.lastFmPassword, lastFmEnabled ?: current?.lastFmEnabled ?: false,
            current?.listenBrainzToken, if (listenBrainzUrl != null) listenBrainzUrl.ifBlank { null } else current?.listenBrainzUrl,
            listenBrainzEnabled ?: current?.listenBrainzEnabled ?: false,
        ))
    }

    /** Saves the complete settings object. Null or blank secrets clear the stored secret. */
    @Synchronized
    fun save(userId: Long, settings: ScrobblingSettingsInput) {
        require(userId > 0) { "userId must be positive" }
        val username = settings.lastFmUsername?.trim()?.takeIf(String::isNotEmpty)
        val password = settings.lastFmPassword?.takeIf(String::isNotBlank)
        val token = settings.listenBrainzToken?.takeIf(String::isNotBlank)
        val url = settings.listenBrainzUrl?.trim()?.takeIf(String::isNotEmpty)
        val encryptedPassword = password?.let(::encrypt)
        val encryptedToken = token?.let(::encrypt)
        dataSource.connection.use { connection ->
            val exists = connection.prepareStatement("SELECT 1 FROM local_user_scrobbling_settings WHERE user_id = ?").use {
                it.setLong(1, userId); it.executeQuery().use(ResultSet::next)
            }
            val sql = if (exists) """UPDATE local_user_scrobbling_settings SET lastfm_username=?, lastfm_password_ciphertext=?, lastfm_enabled=?, listenbrainz_token_ciphertext=?, listenbrainz_url=?, listenbrainz_enabled=? WHERE user_id=?"""
                else """INSERT INTO local_user_scrobbling_settings (lastfm_username,lastfm_password_ciphertext,lastfm_enabled,listenbrainz_token_ciphertext,listenbrainz_url,listenbrainz_enabled,user_id) VALUES (?,?,?,?,?,?,?)"""
            connection.prepareStatement(sql).use { statement ->
                statement.setString(1, username); statement.setString(2, encryptedPassword)
                statement.setBoolean(3, settings.lastFmEnabled); statement.setString(4, encryptedToken)
                statement.setString(5, url); statement.setBoolean(6, settings.listenBrainzEnabled); statement.setLong(7, userId)
                statement.executeUpdate()
            }
        }
    }

    /** Removes the user's settings and encrypted secrets, disabling both providers. */
    @Synchronized
    fun disable(userId: Long) {
        dataSource.connection.use { connection ->
            connection.prepareStatement("DELETE FROM local_user_scrobbling_settings WHERE user_id=?").use {
                it.setLong(1, userId); it.executeUpdate()
            }
        }
    }

    internal fun load(userId: Long): DecryptedScrobblingSettings? = readRow(userId)?.let {
        DecryptedScrobblingSettings(it.username, it.password?.let(::decrypt), it.lastFmEnabled,
            it.token?.let(::decrypt), it.url, it.listenBrainzEnabled)
    }

    private fun readRow(userId: Long): Stored? = dataSource.connection.use { connection ->
        connection.prepareStatement("SELECT lastfm_username,lastfm_password_ciphertext,lastfm_enabled,listenbrainz_token_ciphertext,listenbrainz_url,listenbrainz_enabled FROM local_user_scrobbling_settings WHERE user_id=?").use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rs -> if (!rs.next()) null else Stored(
                rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getString(4), rs.getString(5), rs.getBoolean(6)) }
        }
    }

    private fun encrypt(value: String): String {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        return Base64.getEncoder().encodeToString(nonce + cipher.doFinal(value.toByteArray(Charsets.UTF_8)))
    }

    private fun decrypt(value: String): String {
        val bytes = Base64.getDecoder().decode(value)
        require(bytes.size > NONCE_BYTES) { "Invalid encrypted scrobbling secret" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, bytes, 0, NONCE_BYTES))
        return cipher.doFinal(bytes, NONCE_BYTES, bytes.size - NONCE_BYTES).toString(Charsets.UTF_8)
    }

    private data class Stored(val username: String?, val password: String?, val lastFmEnabled: Boolean,
                              val token: String?, val url: String?, val listenBrainzEnabled: Boolean)

    companion object {
        private const val KEY_FILE = "scrobbling.secret.key"
        private const val KEY_BYTES = 32
        private const val NONCE_BYTES = 12
        private val random = SecureRandom()
        private val keyLocks = ConcurrentHashMap<Path, Any>()

        private fun loadOrCreateKey(path: Path): ByteArray = synchronized(keyLocks.computeIfAbsent(path.toAbsolutePath().normalize()) { Any() }) {
            Files.createDirectories(path.parent)
            if (Files.exists(path)) return@synchronized readKey(path)
            val bytes = ByteArray(KEY_BYTES).also(random::nextBytes)
            val temp = Files.createTempFile(path.parent, ".scrobbling-key-", ".tmp")
            try {
                setOwnerOnly(temp)
                Files.write(temp, bytes)
                try {
                    // A hard link publishes a fully written file atomically and never replaces an existing key.
                    Files.createLink(path, temp)
                } catch (_: java.nio.file.FileAlreadyExistsException) { }
                if (Files.exists(path)) readKey(path) else throw IllegalStateException("Could not create scrobbling encryption key")
            } finally { Files.deleteIfExists(temp) }
        }

        private fun readKey(path: Path): ByteArray {
            val bytes = Files.readAllBytes(path)
            check(bytes.size == KEY_BYTES) { "Invalid scrobbling encryption key at $path" }
            return bytes
        }

        private fun setOwnerOnly(path: Path) {
            try { Files.setPosixFilePermissions(path, setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)) }
            catch (_: UnsupportedOperationException) { path.toFile().setReadable(false, false); path.toFile().setWritable(false, false); path.toFile().setReadable(true, true); path.toFile().setWritable(true, true) }
        }
    }
}
