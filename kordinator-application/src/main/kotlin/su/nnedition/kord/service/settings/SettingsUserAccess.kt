package su.nnedition.kord.service.settings

import su.nnedition.kord.domain.user.UserSettings

interface SettingsUserAccess {
    fun getUserSettings(username: String): UserSettings
    fun getUserSettings(userId: Long, username: String): UserSettings
    fun modifyUserSettings(userId: Long, mutation: (UserSettings) -> Unit): UserSettings
}
