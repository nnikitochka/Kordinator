package su.nnedition.kord.service.settings

import su.nnedition.kord.repository.settings.LocalUserSettingsRepository
import su.nnedition.kord.service.ConfigurationPropertiesService
import su.nnedition.kord.runtime.RuntimeConfiguration

/** Создаёт общее хранилище настроек и специализированные адаптеры настроек. */
internal class SettingsServiceComponents private constructor(
    val properties: ConfigurationPropertiesService,
    val valueStore: SettingsValueStore,
    val userPreferences: SettingsUserPreferences,
    val catalogPreferences: SettingsCatalogPreferences,
    val operationalPreferences: SettingsOperationalPreferences,
    val rateLimitPreferences: SettingsRateLimitPreferences,
    val mailPreferences: SettingsMailPreferences,
    val credentialPreferences: SettingsCredentialPreferences,
    val databasePreferences: SettingsDatabasePreferences,
    val transcodingPreferences: SettingsTranscodingPreferences,
) {
    companion object {
        fun create(
            userSettingsStore: LocalUserSettingsRepository,
            configuration: RuntimeConfiguration,
            properties: ConfigurationPropertiesService,
        ): SettingsServiceComponents {
            val values = SettingsValueStore(properties, configuration)
            return SettingsServiceComponents(
                properties,
                values,
                SettingsUserPreferences(userSettingsStore),
                SettingsCatalogPreferences(values),
                SettingsOperationalPreferences(values),
                SettingsRateLimitPreferences(values),
                SettingsMailPreferences(values),
                SettingsCredentialPreferences(values),
                SettingsDatabasePreferences(values, properties.home),
                SettingsTranscodingPreferences(values),
            )
        }
    }
}
