package su.nnedition.kord.runtime

import su.nnedition.kord.util.LegacyHsqlMigrationUtil
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.util.Properties
import javax.naming.InitialContext
import javax.sql.DataSource

/** Открывает пул каталога или разрешает его настроенный источник JNDI. */
object RuntimeDataSourceFactory {
    private const val LEGACY_HIKARI_PREFIX = "spring.datasource.hikari."

    fun create(configuration: RuntimeConfiguration): DataSource {
        LegacyHsqlMigrationUtil.upgradeFileHsqlDbIfNeeded(configuration::getProperty)

        configuration.databaseJndiName?.takeIf(String::isNotBlank)?.let { name ->
            val context = InitialContext()
            return try {
                context.lookup(name) as DataSource
            } finally {
                context.close()
            }
        }

        val properties = Properties().apply {
            configuration.databaseUrl?.let { setProperty("jdbcUrl", it) }
            configuration.databaseDriver?.let { setProperty("driverClassName", it) }
            setProperty("username", configuration.databaseUsername)
            setProperty("password", configuration.databasePassword)
            val hikariProperties = configuration.prefixedOptions(
                RuntimeConfiguration.DATABASE_HIKARI_PREFIX,
                LEGACY_HIKARI_PREFIX,
            )
            hikariProperties.forEach { (key, value) ->
                setProperty(key.toHikariPropertyName(), value)
            }
        }
        return HikariDataSource(HikariConfig(properties))
    }

    private fun String.toHikariPropertyName(): String = buildString(length) {
        var uppercaseNext = false
        for (character in this@toHikariPropertyName) {
            if (character == '-') {
                uppercaseNext = true
            } else {
                append(if (uppercaseNext) character.uppercaseChar() else character)
                uppercaseNext = false
            }
        }
    }
}
