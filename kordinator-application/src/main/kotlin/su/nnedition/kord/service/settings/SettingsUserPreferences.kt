package su.nnedition.kord.service.settings

import su.nnedition.kord.repository.settings.LocalUserSettingsRepository
import su.nnedition.kord.domain.user.UserSettings

/** Управляет значениями по умолчанию пользовательских настроек, их сохранением, инвалидацией кэша и доступом к аватарам. */
internal class SettingsUserPreferences(
    private val store: LocalUserSettingsRepository,
) : SettingsUserAccess {
    override fun getUserSettings(username: String): UserSettings = store.get(username)

    override fun getUserSettings(userId: Long, username: String): UserSettings = store.get(userId, username)

    override fun modifyUserSettings(userId: Long, mutation: (UserSettings) -> Unit): UserSettings =
        store.modify(userId, mutation) ?: throw LocalUserSettingsAccountMissingException()
}
