package su.nnedition.kord.runtime

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.nio.file.Files
import java.nio.file.Path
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
        return openPool(HikariConfig(properties))
    }

    internal fun createAccounts(configuration: RuntimeConfiguration): HikariDataSource {
        val pool = HikariConfig(connectionProperties(configuration)).apply {
            poolName = "kordinator-db"
            maximumPoolSize = configuration.getIntProperty(RuntimeConfiguration.DATABASE_POOL_MAX_SIZE_KEY, 8)
            minimumIdle = configuration.getIntProperty(RuntimeConfiguration.DATABASE_POOL_MIN_IDLE_KEY, 1)
        }
        return openPool(pool)
    }

    private fun openPool(pool: HikariConfig): HikariDataSource {
        // Проверяем фактический URL до первого подключения, пока драйвер не изменил файлы.
        pool.jdbcUrl?.let(::checkHsqlFileVersion)
        return HikariDataSource(pool)
    }

    private fun checkHsqlFileVersion(url: String) {
        val prefix = "jdbc:hsqldb:file:"
        if (!url.startsWith(prefix, ignoreCase = true)) return
        val database = url.substring(prefix.length).substringBefore(';')
        val metadata = Path.of("$database.properties")
        if (Files.notExists(metadata)) return

        val properties = Properties()
        Files.newInputStream(metadata).use(properties::load)
        val version = properties.getProperty("version", "unknown")
        check(version.matches(Regex("""2(?:\.\d+)+"""))) {
            "Unsupported HSQLDB file version '$version' in $metadata. Kordinator requires HSQLDB 2.x."
        }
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
