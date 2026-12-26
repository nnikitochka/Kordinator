package su.nnedition.kord.repository.user

import su.nnedition.kord.domain.user.LegacyAvatar

interface AvatarMigrationRepository {
    /** Фиксирует завершение миграции только после успешного применения; false оставляет повтор доступным. */
    fun migrate(migrationId: String, apply: (Map<String, Long>, List<LegacyAvatar>) -> Boolean)
}
