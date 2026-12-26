package su.nnedition.kord.service.settings

import su.nnedition.kord.dao.settings.LocalUserSettingsStore
import su.nnedition.kord.service.ConfigurationPropertiesService
import java.util.function.Function

/** Creates the shared settings store and its domain-specific preference adapters. */
internal class SettingsServiceComponents private constructor(
    val properties: ConfigurationPropertiesService,
    val valueStore: SettingsValueStore,
    val userPreferences: SettingsUserPreferences,
    val presentationPreferences: SettingsPresentationPreferences,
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
            userSettingsStore: LocalUserSettingsStore,
            propertyLookup: Function<String, String?>,
            properties: ConfigurationPropertiesService,
        ): SettingsServiceComponents {
            val propertyService = requireNotNull(properties)
            val values = SettingsValueStore(propertyService, requireNotNull(propertyLookup))
            return SettingsServiceComponents(
                propertyService,
                values,
                SettingsUserPreferences(userSettingsStore),
                SettingsPresentationPreferences(values),
                SettingsCatalogPreferences(values),
                SettingsOperationalPreferences(values),
                SettingsRateLimitPreferences(values),
                SettingsMailPreferences(values),
                SettingsCredentialPreferences(values),
                SettingsDatabasePreferences(values),
                SettingsTranscodingPreferences(values),
            )
        }
    }
}
