package su.nnedition.kord.dao.settings

import java.sql.ResultSet
import javax.sql.DataSource

class ScrobblingSettingsDao(private val dataSource: DataSource) {
    internal data class Stored(
        val username: String?,
        val passwordCiphertext: String?,
        val lastFmEnabled: Boolean,
        val tokenCiphertext: String?,
        val url: String?,
        val listenBrainzEnabled: Boolean,
    )

    fun hasEncryptedData(): Boolean = dataSource.connection.use { connection ->
        connection.prepareStatement(
            """SELECT 1 FROM local_user_scrobbling_settings
               WHERE lastfm_password_ciphertext IS NOT NULL OR listenbrainz_token_ciphertext IS NOT NULL""",
        ).use { it.executeQuery().use(ResultSet::next) }
    }

    internal fun readRow(userId: Long): Stored? = dataSource.connection.use { connection ->
        connection.prepareStatement(
            """SELECT lastfm_username, lastfm_password_ciphertext, lastfm_enabled,
                      listenbrainz_token_ciphertext, listenbrainz_url, listenbrainz_enabled
               FROM local_user_scrobbling_settings WHERE user_id = ?""",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows ->
                if (!rows.next()) return null
                Stored(
                    rows.getString(1), rows.getString(2), rows.getBoolean(3),
                    rows.getString(4), rows.getString(5), rows.getBoolean(6),
                )
            }
        }
    }

    internal fun save(userId: Long, settings: Stored) {
        dataSource.connection.use { connection ->
            val exists = connection.prepareStatement(
                "SELECT 1 FROM local_user_scrobbling_settings WHERE user_id = ?",
            ).use { statement ->
                statement.setLong(1, userId)
                statement.executeQuery().use(ResultSet::next)
            }
            val sql = if (exists) {
                """UPDATE local_user_scrobbling_settings
                   SET lastfm_username = ?, lastfm_password_ciphertext = ?, lastfm_enabled = ?,
                       listenbrainz_token_ciphertext = ?, listenbrainz_url = ?, listenbrainz_enabled = ?
                   WHERE user_id = ?"""
            } else {
                """INSERT INTO local_user_scrobbling_settings
                   (lastfm_username, lastfm_password_ciphertext, lastfm_enabled,
                    listenbrainz_token_ciphertext, listenbrainz_url, listenbrainz_enabled, user_id)
                   VALUES (?, ?, ?, ?, ?, ?, ?)"""
            }
            connection.prepareStatement(sql).use { statement ->
                statement.setString(1, settings.username)
                statement.setString(2, settings.passwordCiphertext)
                statement.setBoolean(3, settings.lastFmEnabled)
                statement.setString(4, settings.tokenCiphertext)
                statement.setString(5, settings.url)
                statement.setBoolean(6, settings.listenBrainzEnabled)
                statement.setLong(7, userId)
                statement.executeUpdate()
            }
        }
    }

    fun disable(userId: Long) {
        dataSource.connection.use { connection ->
            connection.prepareStatement("DELETE FROM local_user_scrobbling_settings WHERE user_id = ?").use {
                it.setLong(1, userId)
                it.executeUpdate()
            }
        }
    }
}
