package su.nnedition.kord.runtime.config

import java.nio.file.Path
import java.util.Locale
import su.nnedition.kord.runtime.RuntimeConfiguration

private fun environmentKey(key: String) = key.replace('.', '_').replace('-', '_').uppercase(Locale.ROOT)

internal fun lookupEnvironment(environment: Map<String, String>, key: String): String? =
    environment[key] ?: environment[environmentKey(key)]

/** Выбирает значения по приоритету источников, сохраняя исходные имена параметров. */
internal class RuntimePropertySources(
    private val arguments: Map<String, String>,
    private val systemProperties: Map<String, String>,
    private val environment: Map<String, String>,
    private val application: Map<String, String>,
) {
    private fun lookup(key: String): String? =
        arguments[key] ?: systemProperties[key] ?: lookupEnvironment(environment, key) ?: application[key]

    val home: Path get() = RuntimeDefaults.resolveHome(::lookup)

    fun resolve(file: Map<String, String>): RuntimeConfiguration {
        fun configured(key: String) = lookup(key) ?: file[key]

        // Файл может задавать домашний каталог для производных значений по умолчанию, но читается лишь один раз.
        val defaults = RuntimeDefaults.properties(RuntimeDefaults.resolveHome(::configured))
        val propertyNames = buildSet {
            addAll(arguments.keys)
            addAll(systemProperties.keys)
            addAll(application.keys)
            addAll(file.keys)
            addAll(defaults.keys)
            add(RuntimeConfiguration.DATABASE_JNDI_NAME_KEY)
            add(RuntimeConfiguration.DATABASE_POOL_MAX_SIZE_KEY)
            add(RuntimeConfiguration.DATABASE_POOL_MIN_IDLE_KEY)
            val knownKeys = mapTo(hashSetOf(), ::environmentKey)
            val hikari = environmentKey(RuntimeConfiguration.DATABASE_HIKARI_PREFIX)
            for (key in environment.keys) {
                add(key)
                if ('_' !in key || key in knownKeys) continue
                // У Hikari имя опции после префикса записывается через дефисы.
                if (key.startsWith(hikari)) {
                    val option = key.removePrefix(hikari).lowercase(Locale.ROOT).replace('_', '-')
                    add(RuntimeConfiguration.DATABASE_HIKARI_PREFIX + option)
                } else {
                    add(key.lowercase(Locale.ROOT).replace('_', '.'))
                }
            }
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
}
