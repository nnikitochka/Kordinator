package su.nnedition.kord.repository.settings

import su.nnedition.kord.domain.user.StoredScrobblingSettings

interface ScrobblingSettingsRepository {
    fun hasEncryptedData(): Boolean
    fun readRow(userId: Long): StoredScrobblingSettings?
    fun save(userId: Long, settings: StoredScrobblingSettings)
    fun disable(userId: Long)
}
