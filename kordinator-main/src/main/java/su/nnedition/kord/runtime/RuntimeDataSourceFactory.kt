package su.nnedition.kord.runtime

import su.nnedition.kord.util.LegacyHsqlMigrationUtil
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.util.Properties
import javax.naming.InitialContext
import javax.sql.DataSource

/** Создаёт пул каталога и при необходимости отдельный пул учётных записей. */
object RuntimeDataSourceFactory {
    // Остальные опции Hikari могут менять БД, схему, права или режим транзакций каталога.
    private val sharedPoolOptions = setOf("maximumPoolSize", "minimumIdle", "connectionTimeout")

    internal fun canShareCatalogPool(configuration: RuntimeConfiguration): Boolean =
        configuration.databaseJndiName.isNullOrBlank() &&
            !configuration.containsKey(RuntimeConfiguration.DATABASE_POOL_MAX_SIZE_KEY) &&
            !configuration.containsKey(RuntimeConfiguration.DATABASE_POOL_MIN_IDLE_KEY) &&
            configuration.prefixedOptions(RuntimeConfiguration.DATABASE_HIKARI_PREFIX).keys.all {
                it.toHikariPropertyName() in sharedPoolOptions
            }

    fun create(configuration: RuntimeConfiguration): DataSource {
        LegacyHsqlMigrationUtil.upgradeFileHsqlDbIfNeeded(
            configuration.databaseUrl,
            configuration.databaseJndiName,
        ) {
            configuration.databaseUsername to configuration.databasePassword
        }

        configuration.databaseJndiName?.takeIf(String::isNotBlank)?.let { name ->
            val context = InitialContext()
            return try {
                context.lookup(name) as DataSource
            } finally {
                context.close()
            }
        }

        val properties = connectionProperties(configuration)
        configuration.prefixedOptions(RuntimeConfiguration.DATABASE_HIKARI_PREFIX).forEach { (key, value) ->
            properties.setProperty(key.toHikariPropertyName(), value)
        }
        return HikariDataSource(HikariConfig(properties))
    }

    internal fun createAccounts(configuration: RuntimeConfiguration): HikariDataSource {
        val pool = HikariConfig(connectionProperties(configuration)).apply {
            poolName = "kordinator-db"
            maximumPoolSize = configuration.getIntProperty(RuntimeConfiguration.DATABASE_POOL_MAX_SIZE_KEY, 8)
            minimumIdle = configuration.getIntProperty(RuntimeConfiguration.DATABASE_POOL_MIN_IDLE_KEY, 1)
        }
        return HikariDataSource(pool)
    }

    private fun connectionProperties(configuration: RuntimeConfiguration) = Properties().apply {
        setProperty("jdbcUrl", configuration.databaseUrl)
        configuration.databaseDriver?.let { setProperty("driverClassName", it) }
        setProperty("username", configuration.databaseUsername)
        setProperty("password", configuration.databasePassword)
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
