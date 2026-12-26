package su.nnedition.kord.runtime.config

import java.nio.file.Path
import java.util.Locale
import su.nnedition.kord.runtime.RuntimeConfiguration
import su.nnedition.kord.service.SettingsPropertyMigration

internal fun lookupEnvironment(environment: Map<String, String>, key: String): String? =
    environment[key] ?: environment[key.replace('.', '_').replace('-', '_').uppercase(Locale.ROOT)]

/** Нормализует псевдонимы в каждом источнике до учёта приоритетов источников. */
internal class RuntimePropertySources(
    arguments: Map<String, String>,
    systemProperties: Map<String, String>,
    environment: Map<String, String>,
    application: Map<String, String>,
) {
    private val aliases = SettingsPropertyMigration.getMigratedPropertyKeys()
    private val cli = normalize(arguments, "cli")
    private val jvm = normalize(systemProperties, "jvm")
    private val env = normalize(environment, "environment") { lookupEnvironment(environment, it) }
    private val app = normalize(application, "application.properties")

    private fun lookup(key: String): String? = cli[key] ?: jvm[key] ?: lookupEnvironment(env, key) ?: app[key]

    val home: Path get() = RuntimeDefaults.resolveHome(::lookup)

    fun resolve(properties: Map<String, String>): RuntimeConfiguration {
        val file = normalize(properties, "kordinator.properties")
        fun configured(key: String) = lookup(key) ?: file[key]

        // Файл может задавать домашний каталог для производных значений по умолчанию, но читается лишь один раз.
        val defaults = RuntimeDefaults.properties(RuntimeDefaults.resolveHome(::configured))
        val propertyNames = buildSet {
            addAll(cli.keys)
            addAll(jvm.keys)
            addAll(env.keys)
            for (key in env.keys) {
                if ('_' in key) add(key.lowercase(Locale.ROOT).replace('_', '.'))
            }
            addAll(app.keys)
            addAll(file.keys)
            addAll(defaults.keys)
        }
        val values = buildMap {
            for (key in propertyNames) {
                val value = configured(key) ?: defaults[key] ?: continue
                put(key, value)
            }
        }
        return RuntimeConfiguration(values, null, null) { key, fileValue ->
            lookup(key) ?: fileValue() ?: defaults[key]
        }
    }

    private fun normalize(
        source: Map<String, String>,
        name: String,
        lookup: (String) -> String? = source::get,
    ): Map<String, String> {
        val normalized = LinkedHashMap(source)
        val migrated = mutableMapOf<String, Any?>()
        SettingsPropertyMigration.migrateKeys(aliases, lookup, name, migrated)
        for ((key, value) in migrated) {
            if (value != null) normalized.putIfAbsent(key, value.toString())
        }
        for ((key, value) in source) {
            val canonical = when {
                key.startsWith("spring.liquibase.parameters.") ->
                    RuntimeConfiguration.DATABASE_MIGRATION_PARAMETERS_PREFIX + key.removePrefix("spring.liquibase.parameters.")
                key.startsWith("spring.datasource.hikari.") ->
                    RuntimeConfiguration.DATABASE_HIKARI_PREFIX + key.removePrefix("spring.datasource.hikari.")
                else -> continue
            }
            normalized.putIfAbsent(canonical, value)
        }
        return normalized
    }
}
