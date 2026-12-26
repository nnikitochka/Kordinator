package su.nnedition.kord.service

import java.util.HashMap
import java.util.function.Function
import java.util.function.Supplier
import su.nnedition.kord.dao.settings.LocalUserSettingsStore
import su.nnedition.kord.runtime.RuntimeConfiguration
import su.nnedition.kord.service.settings.SettingsCatalogAccess
import su.nnedition.kord.service.settings.SettingsCredentialAccess
import su.nnedition.kord.service.settings.SettingsDatabaseAccess
import su.nnedition.kord.service.settings.SettingsMailAccess
import su.nnedition.kord.service.settings.SettingsOperationalAccess
import su.nnedition.kord.service.settings.SettingsPresentationAccess
import su.nnedition.kord.service.settings.SettingsRateLimitAccess
import su.nnedition.kord.service.settings.SettingsServiceComponents
import su.nnedition.kord.service.settings.SettingsTranscodingAccess
import su.nnedition.kord.service.settings.SettingsUserAccess
import su.nnedition.kord.service.settings.SettingsValueStore
import su.nnedition.kord.service.settings.SettingsContextExpressionResolver
import su.nnedition.kord.util.Util
import org.slf4j.LoggerFactory

/** Постоянное хранилище настроек приложения, составленное из специализированных компонентов настроек. */
class SettingsService private constructor(
    private val components: SettingsServiceComponents,
) : SettingsCatalogAccess by components.catalogPreferences,
    SettingsOperationalAccess by components.operationalPreferences,
    SettingsRateLimitAccess by components.rateLimitPreferences,
    SettingsTranscodingAccess by components.transcodingPreferences,
    SettingsMailAccess by components.mailPreferences,
    SettingsDatabaseAccess by components.databasePreferences,
    SettingsCredentialAccess by components.credentialPreferences,
    SettingsUserAccess by components.userPreferences,
    SettingsPresentationAccess by components.presentationPreferences {

    private val values: SettingsValueStore = components.valueStore

    constructor(
        userSettingsStore: LocalUserSettingsStore,
        configuration: RuntimeConfiguration,
        properties: ConfigurationPropertiesService,
    ) : this(
        SettingsServiceComponents.create(
            userSettingsStore,
            { key -> configuration.getProperty(key) },
            properties,
        ),
    )

    fun getLogFile(): String = requireNotNull(
        values.getString(LOG_FILE_NAME_PROPERTY, SettingsEnvironment.getDefaultLogFile(components.properties.home)),
    )

    fun init() {
        LOG.info(
            "Java: ${Runtime.version()}, "
                + "OS: ${System.getProperty("os.name")}, "
                + "Memory (max bytes): ${Runtime.getRuntime().maxMemory()}"
        )
    }

    fun save() {
        components.operationalPreferences.setSettingsChanged(System.currentTimeMillis())
        components.properties.save()
    }

    fun buildSpelContext(): MutableMap<String, Any> = HashMap<String, Any>().apply {
        put("KORDINATOR_HOME", components.properties.home)
        put("DEFAULT_MUSIC_FOLDER", Util.getDefaultMusicFolder())
    }

    fun resolveContextualString(value: String, contextSupplier: Supplier<Map<String, Any>>): String =
        SettingsContextExpressionResolver.resolve(value, contextSupplier)

    fun getRememberMeKey(): String? = values.getString(KEY_REMEMBER_ME_KEY, null)

    fun setPropertyLookup(propertyLookup: Function<String, String?>) {
        values.setPropertyLookup(requireNotNull(propertyLookup))
    }

    fun getPlaylistExportFormat(): String =
        requireNotNull(values.getString(KEY_EXPORT_PLAYLIST_FORMAT, DEFAULT_EXPORT_PLAYLIST_FORMAT))

    companion object {
        private val LOG = LoggerFactory.getLogger(SettingsService::class.java)

        private const val KEY_REMEMBER_ME_KEY = "RememberMeKey"
        private const val KEY_EXPORT_PLAYLIST_FORMAT = "PlaylistExportFormat"
        private const val DEFAULT_EXPORT_PLAYLIST_FORMAT = "m3u"
        private const val LOG_FILE_NAME_PROPERTY = "logging.file.name"
    }
}
