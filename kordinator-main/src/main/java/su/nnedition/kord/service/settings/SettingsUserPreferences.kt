package su.nnedition.kord.service.settings

import su.nnedition.kord.dao.settings.LocalUserSettingsStore
import su.nnedition.kord.domain.user.UserSettings

class LocalUserSettingsAccountMissingException : IllegalStateException("User account no longer exists")

/** Owns user preference defaults, persistence, cache invalidation, and avatar access. */
internal class SettingsUserPreferences(
    private val store: LocalUserSettingsStore,
) : SettingsUserAccess {
    override fun getUserSettings(username: String): UserSettings = store.get(username)

    override fun getUserSettings(userId: Long, username: String): UserSettings = store.get(userId, username)

    override fun modifyUserSettings(userId: Long, mutation: (UserSettings) -> Unit): UserSettings =
        store.modify(userId, mutation) ?: throw LocalUserSettingsAccountMissingException()
}
