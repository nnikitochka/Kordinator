package su.nnedition.kord.service.settings

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import su.nnedition.kord.domain.AlbumListType
import su.nnedition.kord.domain.user.UserSettings
import su.nnedition.kord.serialization.KordinatorJson
import java.sql.Connection
import java.sql.SQLException
import java.time.Instant
import javax.sql.DataSource

/** Persists standalone-account preferences without retaining an in-memory copy. */
class LocalUserSettingsStore(private val dataSource: DataSource) {
    /** Returns the stored settings, or the legacy defaults when the account/settings row is absent. */
    fun get(userId: Long, username: String): UserSettings = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT s.settings_json FROM local_user_settings s JOIN local_user u ON u.id=s.user_id WHERE u.id=?",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows ->
                if (rows.next()) decode(rows.getString(1), username) else defaultSettings(username)
            }
        }
    }

    /** Resolves the current account by username; missing/removed accounts receive defaults. */
    fun get(username: String): UserSettings = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT s.settings_json FROM local_user u LEFT JOIN local_user_settings s ON s.user_id=u.id WHERE u.username=?",
        ).use { statement ->
            statement.setString(1, username)
            statement.executeQuery().use { rows ->
                if (rows.next()) rows.getString(1)?.let { decode(it, username) } ?: defaultSettings(username)
                else defaultSettings(username)
            }
        }
    }

    /** Locks the account row and applies a preference patch in the same transaction. */
    fun modify(userId: Long, mutation: (UserSettings) -> Unit): UserSettings? = serializable { connection ->
        val currentUsername = connection.prepareStatement(
            "SELECT username FROM local_user WHERE id=? FOR UPDATE",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows -> if (rows.next()) rows.getString(1) else null }
        } ?: return@serializable null
        val settings = connection.prepareStatement(
            "SELECT settings_json FROM local_user_settings WHERE user_id=?",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows ->
                if (rows.next()) decode(rows.getString(1), currentUsername) else defaultSettings(currentUsername)
            }
        }
        mutation(settings)
        settings.username = currentUsername
        val json = KordinatorJson.storage.encodeToString(settings)
        val updated = connection.prepareStatement(
            "UPDATE local_user_settings SET settings_json=? WHERE user_id=?",
        ).use { statement ->
            statement.setString(1, json)
            statement.setLong(2, userId)
            statement.executeUpdate()
        }
        if (updated == 0) connection.prepareStatement(
            "INSERT INTO local_user_settings (user_id, settings_json) VALUES (?, ?)",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setString(2, json)
            statement.executeUpdate()
        }
        settings
    }

    /** Saves settings for an account id. Returns false if that account has already been removed. */
    fun save(userId: Long, settings: UserSettings): Boolean = try { serializable { connection ->
        val exists = connection.prepareStatement("SELECT 1 FROM local_user WHERE id=?").use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { it.next() }
        }
        if (!exists) return@serializable false
        val json = KordinatorJson.storage.encodeToString(settings)
        val updated = connection.prepareStatement("UPDATE local_user_settings SET settings_json=? WHERE user_id=?").use { statement ->
            statement.setString(1, json)
            statement.setLong(2, userId)
            statement.executeUpdate()
        }
        if (updated == 0) connection.prepareStatement(
            "INSERT INTO local_user_settings (user_id, settings_json) VALUES (?, ?)",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setString(2, json)
            statement.executeUpdate()
        }
        true
    } } catch (failure: SQLException) {
        if (failure.sqlState?.startsWith("23") == true && !accountExists(userId)) false else throw failure
    }

    /** Resolves the account by username within the serializable write transaction. */
    fun save(username: String, settings: UserSettings): Boolean = try { serializable { connection ->
        val userId = connection.prepareStatement("SELECT id FROM local_user WHERE username=?").use { statement ->
            statement.setString(1, username)
            statement.executeQuery().use { rows -> if (rows.next()) rows.getLong(1) else null }
        } ?: return@serializable false
        val json = KordinatorJson.storage.encodeToString(settings)
        val updated = connection.prepareStatement("UPDATE local_user_settings SET settings_json=? WHERE user_id=?").use { statement ->
            statement.setString(1, json)
            statement.setLong(2, userId)
            statement.executeUpdate()
        }
        if (updated == 0) connection.prepareStatement(
            "INSERT INTO local_user_settings (user_id, settings_json) VALUES (?, ?)",
        ).use { statement ->
            statement.setLong(1, userId)
            statement.setString(2, json)
            statement.executeUpdate()
        }
        true
    } } catch (failure: SQLException) {
        if (failure.sqlState?.startsWith("23") == true && !accountExists(username)) false else throw failure
    }

    private fun accountExists(userId: Long): Boolean = dataSource.connection.use { connection ->
        connection.prepareStatement("SELECT 1 FROM local_user WHERE id=?").use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { it.next() }
        }
    }

    private fun accountExists(username: String): Boolean = dataSource.connection.use { connection ->
        connection.prepareStatement("SELECT 1 FROM local_user WHERE username=?").use { statement ->
            statement.setString(1, username)
            statement.executeQuery().use { it.next() }
        }
    }

    private fun decode(json: String, username: String): UserSettings =
        KordinatorJson.storage.decodeFromString<UserSettings>(json).apply { this.username = username }

    private fun defaultSettings(username: String): UserSettings = UserSettings(username).apply {
        changed = Instant.now()
        finalVersionNotificationEnabled = true
        betaVersionNotificationEnabled = false
        songNotificationEnabled = true
        showNowPlayingEnabled = true
        partyModeEnabled = false
        nowPlayingAllowed = true
        autoHidePlayQueue = true
        keyboardShortcutsEnabled = false
        showSideBar = true
        showArtistInfoEnabled = true
        viewAsList = false
        queueFollowingSongs = true
        defaultAlbumList = AlbumListType.RANDOM
        lastFmEnabled = false
        listenBrainzEnabled = false
        playlistVisibility.apply {
            artistVisible = true
            albumVisible = true
            yearVisible = true
            durationVisible = true
            bitRateVisible = true
            formatVisible = true
            fileSizeVisible = true
        }
        mainVisibility.apply {
            trackNumberVisible = true
            artistVisible = true
            durationVisible = true
        }
    }

    private fun <T> serializable(action: (Connection) -> T): T = dataSource.connection.use { connection ->
        val previousAutoCommit = connection.autoCommit
        val previousIsolation = connection.transactionIsolation
        connection.autoCommit = false
        connection.transactionIsolation = Connection.TRANSACTION_SERIALIZABLE
        try {
            val result = action(connection)
            connection.commit()
            result
        } catch (failure: Throwable) {
            connection.rollback()
            throw failure
        } finally {
            connection.transactionIsolation = previousIsolation
            connection.autoCommit = previousAutoCommit
        }
    }
}
