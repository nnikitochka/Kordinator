package su.nnedition.kord.repository.settings

import su.nnedition.kord.domain.user.UserSettings

/** Доступ к настройкам локальных учётных записей. */
interface LocalUserSettingsRepository {
    fun get(userId: Long, username: String): UserSettings
    fun get(username: String): UserSettings

    /** Применяет изменение под блокировкой учётной записи в рамках одной транзакции. */
    fun modify(userId: Long, mutation: (UserSettings) -> Unit): UserSettings?

    fun save(userId: Long, settings: UserSettings): Boolean
    fun save(username: String, settings: UserSettings): Boolean
}
